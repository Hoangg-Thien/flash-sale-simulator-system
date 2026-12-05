# Ablation khi JVM đã nóng: ATOMIC 200 VU

Chạy ngày 2026-12-05, 16:03–17:16, trên cùng máy với chiến dịch v2. Trình duyệt đóng suốt đợt, không có lượt đo nào khác chạy đồng thời. Mỗi bước bắt đầu khi load average dưới 1,0.

**Giao thức:** làm nóng 300 giây ở 200 VU (lượt `rep=0`, không tính), rồi 5 lượt × 60 giây ở 200 VU, chế độ ATOMIC. Lượt rest và monolith xen kẽ, đổi thứ tự mỗi lượt. Monolith là đối chứng trong cùng phiên của từng bước. Lệnh:

```
ORDER_TAG=<tag> python3 load-test/benchmark/run.py load-test/results/purchase-matrix-v2/long-ablation/<bước> \
  [--compose load-test/benchmark/compose-1order.yml] --modes ATOMIC --vus 200 --reps 5 \
  --seconds 60 --warmup-seconds 300 --warmup-vus 200
```

| Bước | Mã Order | Image Order | Compose | Topology hai dịch vụ |
|---|---|---|---|---|
| B0 | `8f285b9` | `flashsale-bench-order:b0` (`sha256:55ca42e8…`) | `compose-1order.yml` | 1 Order × 1 CPU, 2 Inventory × 1 CPU |
| B2 | `987f146` (cây giống `c1a87f7`) | `flashsale-bench-order:b2` (`sha256:adb0feaa…`) | `compose-1order.yml` | 1 Order × 1 CPU, 2 Inventory × 1 CPU |
| B3 | `364e190` (HEAD lúc đo) | `flashsale-bench-order:working` (`sha256:87e871ec…`) | `compose.yml` | 2 Order × 1 CPU, 2 Inventory × 0,5 CPU |

Trường `head` trong `environment.json` là HEAD của repo lúc chạy, không phải commit của image Order. Image thật nằm trong `compose_images`. Inventory dùng `flashsale-bench-inventory:working` (không đổi từ B0). Monolith dùng `flashsale-bench-monolith:3ae96ef`.

## Kết quả

Xác nhận/s, trung vị 5 lượt (min–max). CPU là % của 1 lõi, trung vị theo giây, rồi trung vị 5 lượt.

| Bước | Hai dịch vụ | Từng lượt | CPU Order | CPU order-db | CPU Inventory | Monolith cùng phiên |
|---|---:|---|---|---:|---|---:|
| B0 | 586,6 (578,3–613,7) | 578,3 · 584,2 · 613,7 · 586,6 · 599,4 | 100 | 72 | 22 + 22 | 1.908,3 (1.835,8–1.924,9) |
| B2 | 1.047,1 (1.006,7–1.080,9) | 1.047,6 · 1.047,1 · 1.021,2 · 1.006,7 · 1.080,9 | 100 | 84 | 32 + 32 | 1.887,1 (1.843,5–1.926,3) |
| B3 | 1.108,3 (999,3–1.141,0) | 1.129,6 · 1.141,0 · 999,3 · 1.028,9 · 1.108,3 | 64 + 63 | 99 | 37 + 36 | 1.852,5 (1.830,8–1.910,0) |

CPU monolith ở cả ba phiên: một JVM 150, JVM kia 135–136, mono-db 190–193 (của 2 CPU).

**Đối soát:** cả 30 lượt đo và 6 lượt làm nóng đều qua. Mỗi lượt rest có CONFIRMED = RESERVED, không còn PENDING, tồn kho cộng lại khớp. Không có HTTP ngoài 2xx.

## Đọc kết quả

- **B0 → B3 khi đã nóng:** 586,6 → 1.108,3 xác nhận/s, gấp 1,89 lần.
- **Phần đến từ B2** (bỏ đọc Hibernate thừa, vẫn 1 Order): 586,6 → 1.047,1, tức +460,5, khoảng 88% mức tăng. Ở B0 và B2, Order đều chạm trần 1 CPU. B2 làm mỗi đơn tốn ít CPU Order hơn.
- **Phần đến từ việc chạy 2 Order** (B2 → B3): 1.047,1 → 1.108,3, tức +61,2, khoảng 12%. Khoảng min–max của B2 và B3 chồng lên nhau, nên phần này nằm trong độ dao động giữa các lượt. Ở B3, order-db chạm khoảng 99% của 1 CPU. Order thứ hai không còn chỗ để tăng.
- **So với giao thức lạnh** (làm nóng 15 giây, 3 × 10 giây, [`B0-atomic`](../B0-atomic/), [`B2-atomic`](../B2-atomic/), [`B3-atomic`](../B3-atomic/)): B0 216,6 → B2 464,2 → B3 667,7, gấp 3,08 lần, trong đó B2 chiếm 55% và 2 Order chiếm 45%. Khi đã nóng, mức tăng nhỏ hơn nhiều (1,89 lần), và gần như toàn bộ đến từ B2. Một cách giải thích, chưa đo riêng cho Order: ở giao thức lạnh, một phần CPU của Order còn dành cho biên dịch JIT (như đã đo ở monolith), và thêm node Order chia phần đó ra hai JVM.
- **Monolith** vẫn cao hơn hai dịch vụ ở mọi bước. Cả hai hệ khi nóng đều bị giới hạn bởi database: mono-db dùng khoảng 190% của 2 CPU, order-db dùng 99% của 1 CPU.
- **Độ lặp lại:** đợt [`long-atomic-200-warm300`](../long-atomic-200-warm300/) trước đó (cùng giao thức, cấu hình B3, trình duyệt mở) cho rest 1.024,4 (949,0–1.145,9) và monolith 1.736,7. Đợt này cho B3 1.108,3 và monolith 1.852,5. Chênh lệch giữa hai đợt lớn cỡ khoảng min–max trong một đợt.

## Tệp

Mỗi thư mục bước có `results.json` (số đo, CPU và đối soát của mọi lượt), `environment.json` và thư mục từng lượt (`summary.json`, `result.json`, `cpu.json`). Mẫu k6 thô và ảnh chụp SQL (`*.gz`) chỉ giữ trên máy đo.
