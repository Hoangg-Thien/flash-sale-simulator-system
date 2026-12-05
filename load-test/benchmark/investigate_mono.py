"""Đo vì sao hai JVM monolith dùng CPU lệch nhau ở tải cao. Chỉ đo, không đổi cấu hình monolith.

Lặp lại lượt mono của run.py (cùng compose, reset, k6 và purchase.js) cho một chế độ, đồng thời ghi:
- số request theo từng URL đích (tag k6) và theo từng instance (actuator http.server.requests);
- Hikari: số luồng chờ kết nối (mỗi giây) và tổng thời gian chờ lấy kết nối;
- GC, trạng thái luồng JVM, CPU cgroup mỗi giây;
- pg_stat_activity của mono-db hai lần mỗi giây, gom theo instance, state và wait_event.
Chạy từ gốc repo khi không có tải khác.
"""

import argparse
import collections
import gzip
import json
import os
import subprocess
import sys
import threading
import time
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output", type=Path)
parser.add_argument("--mode", default="ATOMIC")
parser.add_argument("--vus", default="20,100,200")
parser.add_argument("--seconds", type=int, default=10)
args = parser.parse_args()
out = args.output.resolve()
out.mkdir(parents=True, exist_ok=False)
project = "mono-inv-" + uuid.uuid4().hex[:8]
compose = ["docker", "compose", "-p", project, "-f", "load-test/benchmark/compose.yml"]
os.environ["MODE"] = args.mode
NODES = ("mono-a", "mono-b")


def run(command, **kw):
    return subprocess.check_output(command, text=True, **kw).strip()


def sql(query):
    return run([*compose, "exec", "-T", "mono-db", "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "bench", "-c", query])


def reset():
    sql("TRUNCATE products RESTART IDENTITY CASCADE; INSERT INTO products(name,price) SELECT 'sku-' || i,10 FROM generate_series(1,32) i")
    sql("INSERT INTO inventory(product_id,stock) SELECT i,100000 FROM generate_series(1,32) i")
    run([*compose, "exec", "-T", "mono-redis", "redis-cli", "FLUSHDB"])


def ids():
    return {s: run([*compose, "ps", "-q", s]) for s in (*NODES, "mono-db")}


def ip(container):
    return run(["docker", "inspect", "-f", "{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}", container])


def usage(cid):
    for line in Path(f"/sys/fs/cgroup/system.slice/docker-{cid}.scope/cpu.stat").read_text().splitlines():
        k, v = line.split()
        if k == "usage_usec":
            return int(v)


def metric(node_ip, name, tag=None):
    url = f"http://{node_ip}:8080/actuator/metrics/{name}" + (f"?tag={tag}" if tag else "")
    try:
        with urllib.request.urlopen(url, timeout=5) as r:
            return {m["statistic"]: m["value"] for m in json.load(r)["measurements"]}
    except Exception as e:  # metric may not exist yet
        return {"error": str(e)}


def snapshot(node_ips):
    data = {}
    for node, a in node_ips.items():
        data[node] = {
            "requests": metric(a, "http.server.requests", "uri:/api/v1/orders"),
            "hikari_acquire": metric(a, "hikaricp.connections.acquire"),
            "hikari_usage": metric(a, "hikaricp.connections.usage"),
            "hikari_max": metric(a, "hikaricp.connections.max"),
            "gc_pause": metric(a, "jvm.gc.pause"),
            "gc_overhead": metric(a, "jvm.gc.overhead"),
            "threads_live": metric(a, "jvm.threads.live"),
            "tomcat_busy": metric(a, "tomcat.threads.busy"),
        }
    return data


def delta(before, after):
    res = {}
    for node in before:
        d = {}
        for name in before[node]:
            b, a = before[node][name], after[node][name]
            d[name] = {k: (round(a[k] - b.get(k, 0), 4) if k in ("COUNT", "TOTAL_TIME", "TOTAL") else a[k])
                       for k in a if k != "error"}
        res[node] = d
    return res


class Sampler(threading.Thread):
    def __init__(self, fn, period):
        super().__init__(daemon=True)
        self.fn, self.period, self.stop, self.rows = fn, period, threading.Event(), []

    def run(self):
        while not self.stop.is_set():
            t = time.monotonic()
            try:
                self.rows.append(self.fn())
            except Exception as e:
                self.rows.append({"error": str(e)})
            self.stop.wait(max(0, self.period - (time.monotonic() - t)))

    def finish(self):
        self.stop.set()
        self.join()
        return self.rows


def trial(vus, seconds, warm, cids, node_ips, ip_to_node):
    name = f"{args.mode}-{vus}" + ("-warmup" if warm else "")
    folder = out / name
    folder.mkdir()
    reset()
    script = (ROOT / "load-test/benchmark/purchase.js").read_text()
    # Only change: tag each sample with its target URL so requests can be counted per instance.
    script = script.replace("tags: { name: 'POST orders' }", "tags: { name: 'POST orders', target: urls[seq % urls.length] }")
    assert "target: urls" in script
    (folder / "purchase-tagged.js").write_text(script)
    before = snapshot(node_ips)
    last = {"t": time.monotonic(), **{s: usage(c) for s, c in cids.items()}}

    def cpu():
        nonlocal last
        now = {"t": time.monotonic(), **{s: usage(c) for s, c in cids.items()}}
        row = {s: round((now[s] - last[s]) / ((now["t"] - last["t"]) * 1e4), 1) for s in cids}
        last = now
        return row

    def pg():
        rows = json.loads(sql("""SELECT coalesce(json_agg(t),'[]') FROM (
            SELECT host(client_addr) ip, state, coalesce(wait_event_type,'-') wtype, coalesce(wait_event,'-') wevent, count(*) n
            FROM pg_stat_activity WHERE datname='bench' AND backend_type='client backend' AND pid<>pg_backend_pid()
            GROUP BY 1,2,3,4) t"""))
        for r in rows:
            r["node"] = ip_to_node.get(r.pop("ip"), "other")
        return rows

    def pending():
        return {n: metric(a, "hikaricp.connections.pending").get("VALUE") for n, a in node_ips.items()} | \
               {n + "_active": metric(a, "hikaricp.connections.active").get("VALUE") for n, a in node_ips.items()}

    samplers = {"cpu": Sampler(cpu, 1), "pg": Sampler(pg, 0.5), "hikari": Sampler(pending, 1)}
    for s in samplers.values():
        s.start()
    with (folder / "console.txt").open("w") as log:
        subprocess.run(["docker", "run", "--rm", "--user", f"{os.getuid()}:{os.getgid()}", "--network", project + "_default",
                        "-v", f"{folder}:/out", "-v", f"{folder}/purchase-tagged.js:/purchase.js:ro", "grafana/k6:1.0.0", "run",
                        "--quiet", "--out", "json=/out/samples.json.gz", "-e", "URLS=http://mono-a:8080,http://mono-b:8080",
                        "-e", "MODE=" + args.mode, "-e", "KEY=trial", "-e", f"VUS={vus}", "-e", f"DURATION={seconds}s",
                        "/purchase.js"], check=True, stdout=log, stderr=log)
    series = {k: s.finish() for k, s in samplers.items()}
    after = snapshot(node_ips)

    per_target = collections.Counter()
    per_target_ms = collections.defaultdict(list)
    with gzip.open(folder / "samples.json.gz", "rt") as f:
        for line in f:
            s = json.loads(line)
            if s["type"] == "Point" and s["metric"] == "http_req_duration":
                t = s["data"]["tags"].get("target", "?")
                per_target[t] += 1
                per_target_ms[t].append(s["data"]["value"])
    lat = {t: {"n": len(v), "p50": sorted(v)[len(v) // 2], "mean": round(sum(v) / len(v), 1)} for t, v in per_target_ms.items()}

    pg_by = collections.Counter()
    for snap in series["pg"]:
        if isinstance(snap, list):
            for r in snap:
                pg_by[(r["node"], r["state"], r["wtype"], r["wevent"])] += r["n"]
    n_pg = sum(isinstance(s, list) for s in series["pg"]) or 1
    pg_avg = sorted(({"node": k[0], "state": k[1], "wait_type": k[2], "wait_event": k[3], "avg_sessions": round(v / n_pg, 2)}
                     for k, v in pg_by.items()), key=lambda r: -r["avg_sessions"])
    cpu_rows = [r for r in series["cpu"] if "error" not in r]
    cpu_med = {s: sorted(r[s] for r in cpu_rows)[len(cpu_rows) // 2] for s in cids} if cpu_rows else {}
    hk = [r for r in series["hikari"] if "error" not in r]
    hikari_med = {k: sorted(r[k] for r in hk if r[k] is not None)[len(hk) // 2] for k in hk[0]} if hk else {}
    summary = {"vus": vus, "warmup": warm, "k6_requests_per_target": dict(per_target), "k6_latency_per_target_ms": lat,
               "server": delta(before, after), "cpu_median_1s": cpu_med, "hikari_median_1s": hikari_med,
               "pg_avg_sessions": pg_avg, "pg_samples": n_pg}
    (folder / "summary-investigation.json").write_text(json.dumps(summary, indent=2))
    (folder / "series.json").write_text(json.dumps(series))
    print(name, json.dumps({"per_target": dict(per_target), "cpu": cpu_med, "hikari": hikari_med}), flush=True)
    return summary


try:
    run([*compose, "up", "-d", "--wait", "mono-a", "mono-b"])
    cids = ids()
    node_ips = {n: ip(cids[n]) for n in NODES}
    ip_to_node = {v: k for k, v in node_ips.items()}
    trial(100, 15, True, cids, node_ips, ip_to_node)
    results = [trial(int(v), args.seconds, False, cids, node_ips, ip_to_node) for v in args.vus.split(",")]
    (out / "results.json").write_text(json.dumps(results, indent=2))
finally:
    subprocess.run([*compose, "down", "-v"], check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
