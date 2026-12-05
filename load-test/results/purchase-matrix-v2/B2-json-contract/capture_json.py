"""Capture raw POST/GET /api/v1/orders bodies from a fresh default Compose stack (images must be built)."""

import json
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid

out = sys.argv[1]
project = "jsondiff-" + uuid.uuid4().hex[:8]
dc = ["docker", "compose", "-p", project, "-f", "docker-compose.yml"]
env = {"ORDER_PORT": "0", **__import__("os").environ}
env["ORDER_PORT"] = "0"


def call(method, url, body=None, key=None):
    req = urllib.request.Request(url, method=method, data=None if body is None else json.dumps(body).encode())
    req.add_header("Content-Type", "application/json")
    if key:
        req.add_header("Idempotency-Key", key)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, r.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()


subprocess.check_call([*dc, "up", "--no-build", "-d", "--wait"], env=env, stdout=subprocess.DEVNULL)
try:
    base = "http://" + subprocess.check_output([*dc, "port", "order-service", "8080"], env=env, text=True).strip()
    api = base + "/api/v1"
    status, product = call("POST", api + "/products", {"name": "Bàn phím demo", "price": 25.5, "initialStock": 3})
    assert status in (200, 201), (status, product)
    pid = json.loads(product)["id"]
    steps = [("new-A", "a", 2), ("replay-A", "a", 2), ("rejected-B", "b", 3), ("replay-B", "b", 3),
             ("conflict-A", "a", 1), ("new-C", "c", 1)]
    captured = []
    for name, key, qty in steps:
        for _ in range(60):
            status, body = call("POST", api + "/orders", {"productId": pid, "quantity": qty}, key)
            if status != 503:
                break
            time.sleep(0.5)
        captured.append({"step": name, "status": status, "body": body})
    for item in list(captured):
        try:
            oid = json.loads(item["body"]).get("id")
        except Exception:
            oid = None
        if oid:
            status, body = call("GET", f"{api}/orders/{oid}")
            captured.append({"step": "GET " + item["step"], "status": status, "body": body})
finally:
    subprocess.call([*dc, "down", "-v"], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

ts = re.compile(r'"(requestedAt|completedAt|timestamp|requestId)":"[^"]+"')
lat = re.compile(r'"latencyMs":\d+')
with open(out, "w") as f:
    for item in captured:
        f.write(f"{item['step']} {item['status']} RAW {item['body']}\n")
    for item in captured:
        norm = lat.sub('"latencyMs":<n>', ts.sub(lambda m: f'"{m.group(1)}":"<ts>"', item["body"]))
        f.write(f"{item['step']} {item['status']} NORM {norm}\n")
print(open(out).read())
