# Kế hoạch: cải thiện thông lượng Order + Inventory và đo lại

## Bối cảnh

Benchmark `purchase-matrix` (commit `7e31a58`) cho thấy bản tách Order + Inventory có thông lượng xác nhận thấp hơn monolith khoảng 2,2–3,8 lần ở cả 12 tổ hợp. Ví dụ ATOMIC 200 VU: **212,2 so với 663,9 đơn/s**. Ở 20 VU, p50 của bản tách là ~194 ms so với 31 ms. Tải thấp mà chênh lớn như vậy cho thấy có nút cổ chai cụ thể, không chỉ là chi phí của một chặng HTTP.

Mục tiêu:
1. Chứng minh nút cổ chai bằng số đo, không phỏng đoán.
2. Sửa từng nguyên nhân, **mỗi lần một thay đổi**, để biết mỗi bước đóng góp bao nhiêu.
3. Chạy lại toàn bộ ma trận ở cấu hình cuối, cập nhật README và dòng CV bằng số đo thật.

Không thay đổi: bảo đảm không bán vượt tồn, idempotency, reconciler, thứ tự "commit PENDING trước, gọi HTTP ngoài transaction" ([ADR-003](../adr/ADR-003-reservation-and-reconciliation.md)).

## Giả thuyết nguyên nhân

| # | Nguyên nhân | Bằng chứng trong code |
|---|---|---|
| H1 | Chỉ có **1 Order × 1 CPU** nhận toàn bộ tải. Monolith có 2 instance × 1,5 CPU ở tầng đầu vào. Inventory gần như rảnh. | `load-test/benchmark/compose.yml` (service `order`); `run.py:79` dùng `URLS=http://order:8080` |
| H2 | HTTP client là `SimpleClientHttpRequestFactory` (`HttpURLConnection`), mặc định chỉ giữ 5 kết nối keep-alive cho mỗi host, nên ở 100–200 VU phải mở TCP mới liên tục. | `services/order-service/.../client/InventoryHttp.java:25` |
| H3 | Mỗi lượt mua tốn nhiều lượt DB ở order_db (1 CPU): SELECT theo key → INSERT orders → INSERT order_items (tx 1), UPDATE CONFIRMED (autocommit), rồi `get()` đọc lại trong tx thứ 2. Monolith chỉ cần 1 transaction. | `OrderService.purchase` / `claim` / `finish` / `get` (`OrderService.java:39-100`) |
| H4 | Chi phí bản chất: JSON hai chiều, thêm một chặng mạng, thread Order bị block khi chờ Inventory. | Không sửa, chỉ đo phần còn lại sau H1–H3. |

## Các bước

### Bước 0 — Đo nền và thu thập bằng chứng CPU
- Trong `load-test/benchmark/run.py`, khi k6 đang chạy, lấy mẫu `docker stats --no-stream` mỗi giây cho các container của kiến trúc đang đo. Lưu `cpu.json` vào thư mục của từng lượt.
- Thêm tham số `--modes` (mặc định cả 4 chế độ) và `--archs` nếu chưa có, để chạy ablation riêng cho ATOMIC.
- Chạy **B0 = code hiện tại, chỉ ATOMIC**, trên đúng máy sẽ dùng cho các bước sau. Không so với số cũ nếu máy, kernel hoặc Docker đã thay đổi.
- Kỳ vọng: CPU của container `order` chạm ~100% của 1 CPU, còn `inventory-*` thấp. Nếu không đúng, xem lại H1 trước khi làm tiếp.

### Bước 1 — HTTP client có connection pool (H2)
- `InventoryHttp`: đổi `SimpleClientHttpRequestFactory` sang `JdkClientHttpRequestFactory` (java.net.http.HttpClient, có sẵn trong Spring 6.1+, **không thêm dependency**). Cấu hình `HttpClient.newBuilder().version(HTTP_1_1).connectTimeout(connectMs)`, `factory.setReadTimeout(readMs)`.
  - Kiểm tra phiên bản Spring Boot trong `pom.xml` gốc. Nếu thấp hơn 3.2 thì dùng Apache HttpClient 5 (`PoolingHttpClientConnectionManager`, maxPerRoute ≥ 200).
- Giữ đúng ngữ nghĩa timeout và retry hiện có: các kịch bản gây lỗi dùng read timeout 30 s để điều khiển thứ tự sự kiện.
- Đo **B1** (ATOMIC).

### Bước 2 — Bớt lượt DB trong luồng mua (H3)
- `claim`: INSERT … ON CONFLICT DO NOTHING RETURNING trước, chỉ gọi `findByIdempotencyKey` khi không có id trả về (đường replay). Bớt 1 SELECT cho mỗi đơn mới.
- INSERT `order_items` dùng `RETURNING unit_price` để giữ lại giá.
- `finish`: thêm `RETURNING order_status, completed_at` và trả kết quả về `purchase`.
- `purchase`: với đơn mới, dựng `OrderResponse` từ dữ liệu đã có trong bộ nhớ (id, product, quantity, unit_price, status), bỏ lệnh `get()` đọc lại. Đường replay và GET `/orders/{id}` vẫn dùng `get()`.
  - Đọc `OrderResponse.from(...)` và `OrderItemResponse` để bảo đảm JSON trả về **giống hệt** trước đây (các trường, định dạng giá, `completedAt`).
- Kết quả: còn 1 transaction ghi và 1 UPDATE, không còn tx đọc.
- Đo **B2** (ATOMIC).

### Bước 3 — Chia lại tài nguyên: 2 instance Order (H1)
- `compose.yml`: tách `order` thành `order-a`, `order-b` dùng chung `order-db`. Giữ tổng ngân sách JVM 3 CPU / 1.536 MiB như monolith: **Order 2 × 1 CPU / 512 MiB, Inventory 2 × 0,5 CPU / 256 MiB**. Kiểm tra Inventory vẫn khởi động ổn với 256 MiB, nếu không thì chia lại nhưng giữ tổng không đổi.
- `run.py:79`: `URLS=http://order-a:8080,http://order-b:8080`, round-robin giống monolith. Cập nhật mọi chỗ trong `run.py` đang nhắc tên service `order` (healthcheck, `docker run … java --version`, lấy log).
- Reconciler chạy trên cả hai Order: xác nhận `UPDATE … WHERE next_attempt_at<=now() RETURNING` (`OrderService.reconcile(long)`) bảo đảm chỉ một instance xử lý mỗi đơn. Cần có test hoặc diễn tập chứng minh điều này.
- (Tùy chọn) Thêm một cấu hình phụ "order_db 2 CPU" để xem order_db có còn là giới hạn không. Ghi rõ đây là biến thể, không phải cấu hình chính.
- Đo **B3** (ATOMIC).

### Bước 4 — Chiến dịch đầy đủ
- Chạy lại toàn bộ ma trận 4 chế độ × 3 VU × 3 lượt × 2 kiến trúc ở cấu hình B3, lưu vào `load-test/results/purchase-matrix-v2/` (giữ nguyên `purchase-matrix/` cũ).
- Dùng `report.py` và `archive.py` như cũ.

## Tệp sẽ sửa

- `services/order-service/src/main/java/com/hthien/flash_sale/client/InventoryHttp.java`
- `services/order-service/src/main/java/com/hthien/flash_sale/service/OrderService.java`
- `load-test/benchmark/compose.yml`, `load-test/benchmark/run.py` (có thể cả `report.py` để in bảng ablation)
- `docs/benchmarks/README.md`, `README.md` (bảng thông lượng), `docs/adr/ADR-002-service-boundaries.md` nếu cấu hình triển khai đổi

## Kiểm chứng

1. `mvn -B clean verify` sau **mỗi** bước sửa code.
2. Chạy `scripts/reliability/faults.py` và `scripts/reliability/redis_recovery.py` sau Bước 1 và Bước 3. Đổi HTTP client và chạy 2 Order có thể làm thay đổi hành vi khi lỗi.
3. Chạy `python3 scripts/smoke-orders.py` trên Compose mặc định.
4. Mỗi lượt benchmark vẫn phải đạt bộ đối soát sẵn có: 0 bán vượt tồn, lệch tồn bằng 0, không còn PENDING, ID HTTP khớp DB. `run.py` tự dừng nếu sai.
5. So sánh JSON response của `POST /api/v1/orders` trước và sau Bước 2 (đơn mới và replay) để bảo đảm không đổi hợp đồng API.

## Môi trường

Chạy benchmark trên Linux hoặc WSL2 có Docker (`prepare.sh` và `run.py` dùng bash/Linux). Cùng một máy cho B0–B3 và chiến dịch đầy đủ, không chạy tải khác đồng thời.

## Kết quả cần ghi lại

| Bước | Thay đổi | Xác nhận/s ATOMIC 20 / 100 / 200 VU | CPU order / inventory / order_db |
|---|---|---|---|
| B0 | Code hiện tại | 117,9 / 180,5 / 216,6 | 100 / 28+27 / 23 · 100 / 22+19 / 28 · 100 / 19+15 / 30 |
| B1 | + HTTP pool (`java.net.http`) | 87,4 / 125,8 / 157,5 (chậm hơn) | 100 / 18+19 / 16 · 100 / 21+19 / 22 · 100 / 18+18 / 22 |
| B1b | HTTP pool bằng Apache HttpClient 5 thay cho B1 | 103,8 / 166,3 / 207,8 (không cải thiện) | 100 / 24+27 / 18 · 100 / 21+24 / 28 · 100 / 27+27 / 31 |
| B2 | Hoàn tác pool + bỏ lệnh đọc dư qua Hibernate | 270,6 / 394,4 / 464,2 | 100 / 37+40 / 33 · 100 / 27+28 / 41 · 100 / 20+20 / 45 |
| B3 | + 2 Order, chia lại CPU | 351,4 / 573,1 / 667,7 | 73+60 / 50+50 / 38 · 45+39 / 50+50 / 59 · 42+41 / 50+44 / 64 |
| Chiến dịch đầy đủ (cấu hình B3) | Ma trận 4 × 3 × 3 × 2 | 251,8 / 473,9 / 560,1 | 65+66 / 50+50 / 31 · 58+68 / 50+50 / 54 · 39+39 / 50+49 / 60 |
| Monolith | Mốc `monolith-v1`, chiến dịch đầy đủ | 482,8 / 505,0 / 666,0 | mono-a+mono-b / mono-db: 150+150 / 66 · 150+148 / 75 · 150+66 / 88 |

CPU: % của một CPU, trung vị theo giây của từng lượt rồi trung vị của 3 lượt, theo thứ tự 20 · 100 · 200 VU. Mỗi ô ghi order / inventory-a+inventory-b / order_db. Ở B3, order ghi theo order-a+order-b. Mỗi đợt ablation có mốc monolith đo cùng đợt: B0 365,7 / 495,5 / 634,7; B1 388,8 / 464,4 / 601,6; B1b 428,6 / 536,5 / 739,3; B2 438,9 / 514,2 / 635,5; B3 438,8 / 516,2 / 626,0. Số liệu: `load-test/results/purchase-matrix-v2/`.

Các số trên đo bằng lượt 10 giây, khi JVM còn lạnh. Đo lại B0, B2 và B3 khi đã nóng (làm nóng 300 giây ở 200 VU, 5 lượt × 60 giây, ATOMIC 200 VU, monolith cùng phiên, [long-ablation](../../load-test/results/purchase-matrix-v2/long-ablation/README.md)):

| Bước | Xác nhận/s (min–max) | CPU order / inventory a+b / order_db | Monolith cùng phiên |
|---|---:|---|---:|
| B0 | 586,6 (578,3–613,7) | 100 / 22+22 / 72 | 1.908,3 |
| B2 | 1.047,1 (1.006,7–1.080,9) | 100 / 32+32 / 84 | 1.887,1 |
| B3 | 1.108,3 (999,3–1.141,0) | 64+63 / 37+36 / 99 | 1.852,5 |

Khi đã nóng, B0 → B3 gấp 1,89 lần, nhỏ hơn nhiều so với 3,08 lần ở lượt 10 giây. Khoảng 88% mức tăng đến từ B2. Order thứ hai chỉ thêm 61,2, nằm trong độ dao động, vì order_db chạm 99% của 1 CPU. Ở lượt 10 giây, Order thứ hai chiếm 45% mức tăng.

Dòng CV, dùng số khi đã nóng:
> …built a reproducible k6 benchmark with per-trial stock reconciliation and raised split-service throughput at 200 VUs from 587 to **1,108** orders/s (median of five 60 s runs after a 5-minute warm-up) by removing redundant Hibernate reads from the purchase path; the Order database is now the bottleneck.

Số trong dòng CV: 586,6 (B0) và 1.108,3 (B3), cùng giao thức và cùng ngân sách 3 CPU / 1.536 MiB cho JVM. Dòng CV không ghi số monolith và không ghi việc chạy hai Order, vì phần đóng góp của Order thứ hai nằm trong độ dao động.

Dòng CV cũ, dùng lượt 10 giây (không dùng nữa):
> …benchmarked against the monolith baseline and raised split-service throughput from 217 to **560** orders/s at 200 VUs (monolith on the same CPU budget: 666) by removing redundant Hibernate reads from the purchase path and scaling Order to two nodes.

Số trong dòng CV cũ: 216,6 là B0 ATOMIC 200 VU đo lại trên cùng máy. 560,1 và 666,0 lấy từ chiến dịch đầy đủ ở cấu hình B3. Đã bỏ "HTTP connection pooling" vì đo cho thấy pool kết nối không cải thiện (B1, B1b). Nguyên nhân được ghi là các lệnh đọc dư qua Hibernate, không phải "fewer DB round-trips", vì phần tốn là CPU của lớp ORM. Dòng CV không ghi tỷ số với monolith, vì [điều tra monolith](../../load-test/results/purchase-matrix-v2/mono-investigation/README.md) cho thấy hai hệ chưa cùng bão hòa CPU: một JVM monolith kẹt ở pool kết nối, còn phía hai dịch vụ Inventory chạm trần trong khi Order dư CPU. Số đo cũng dao động giữa các đợt: B3 ablation 667,7 so với 560,1 ở chiến dịch đầy đủ. Chiến dịch đầu, trên kernel cũ, đo được 212,2.
