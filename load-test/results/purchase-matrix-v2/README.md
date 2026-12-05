# Chiến dịch purchase-matrix v2: tìm nút cổ chai và đo lại

Thực hiện [kế hoạch cải thiện thông lượng](../../../docs/benchmarks/KE_HOACH_CAI_THIEN_THONG_LUONG.md) trên một máy (AMD Ryzen 5 7535HS, 12 luồng, 14 GiB, Linux 7.0.0-44, Docker 29.10.0). Chiến dịch cũ [`purchase-matrix/`](../purchase-matrix/) chạy trên kernel 7.0.0-43, nên B0 được đo lại trên máy này thay vì dùng số cũ. Mỗi bước chỉ đổi một thứ. Mỗi bước đo ATOMIC: làm nóng, rồi 20/100/200 VU × 3 lượt × 2 kiến trúc. Monolith chạy cùng đợt để làm mốc đối chứng, vì máy dao động giữa các đợt. Mọi lượt đều qua bộ đối soát của `run.py`: 0 bán vượt tồn, lệch tồn bằng 0, không còn PENDING, ID HTTP khớp DB.

CPU lấy từ `usage_usec` của cgroup v2 mỗi giây trong lúc k6 chạy (cùng bộ đếm mà `docker stats` dùng). 100% = một CPU đầy. Ô CPU là trung vị theo giây của từng lượt, rồi lấy trung vị của 3 lượt. Trần CPU: order 100% (B0–B2) hoặc 2 × 100% (B3), inventory 2 × 100% (B0–B2) hoặc 2 × 50% (B3), order_db 100%.

## Ablation khi JVM đã nóng (số chính)

[long-ablation/](long-ablation/README.md): ATOMIC 200 VU, làm nóng 300 giây ở 200 VU, rồi 5 lượt × 60 giây. Monolith chạy xen kẽ trong cùng phiên với từng bước. Trình duyệt đóng suốt đợt. Cả 30 lượt đo và 6 lượt làm nóng đều qua đối soát.

| Bước | Hai dịch vụ, xác nhận/s (min–max) | CPU % Order / Inventory a+b / order_db | Monolith cùng phiên (min–max) | CPU % mono-a + mono-b / mono-db |
|---|---:|---|---:|---|
| B0 | 586,6 (578,3–613,7) | 100 / 22+22 / 72 | 1.908,3 (1.835,8–1.924,9) | 150+136 / 193 |
| B2 | 1.047,1 (1.006,7–1.080,9) | 100 / 32+32 / 84 | 1.887,1 (1.843,5–1.926,3) | 150+135 / 191 |
| B3 | 1.108,3 (999,3–1.141,0) | 64+63 / 37+36 / 99 | 1.852,5 (1.830,8–1.910,0) | 135+150 / 190 |

- **B0 → B3: 586,6 → 1.108,3, gấp 1,89 lần.**
- **B2 đem lại khoảng 88% mức tăng** (+460,5). Ở B0 và B2, Order đều ở 100% của 1 CPU. Bỏ các lệnh đọc Hibernate thừa làm mỗi đơn tốn ít CPU Order hơn.
- **Order thứ hai đem lại khoảng 12%** (+61,2). Khoảng min–max của B2 và B3 chồng lên nhau, nên phần này nằm trong độ dao động. Ở B3, order_db dùng 99% của 1 CPU và trở thành giới hạn.
- **Mức tăng khi nóng nhỏ hơn nhiều so với khi lạnh.** Ở lượt 10 giây (bảng lịch sử dưới đây), B0 → B3 là 216,6 → 667,7, gấp 3,08 lần, và Order thứ hai chiếm 45% mức tăng. Số báo cáo là số khi đã nóng.

## Lịch sử: ablation ATOMIC với lượt 10 giây

Các số trong mục này đo bằng giao thức lạnh: làm nóng 15 giây ở 100 VU, rồi 3 lượt 10 giây ở mỗi mức VU. JVM chưa nóng hẳn, nên số thấp hơn, dao động giữa các đợt, và phóng đại phần đóng góp của Order thứ hai. Mục này giữ lại để ghi quá trình tìm nút cổ chai. Commit `987f146` và `94f5a33` là hash trước khi viết lại lịch sử nhánh. Cây mã của chúng giống hệt `c1a87f7` và `31fe795` trên nhánh hiện tại.

| Thư mục | Commit mã đo | Thay đổi |
|---|---|---|
| [B0-atomic](B0-atomic/) | `8f285b9` | Mã gốc (HttpURLConnection), 1 Order × 1 CPU, 2 Inventory × 1 CPU |
| [B1-atomic](B1-atomic/) | `13b57b2` | + HTTP client `java.net.http` có pool (JdkClientHttpRequestFactory) |
| [B1b-atomic](B1b-atomic/) | `4452fd8` | Thay B1 bằng Apache HttpClient 5 có pool (200/route) |
| [B2-atomic](B2-atomic/) | `987f146` | Bỏ B1/B1b (`7d2fb24`, về HttpURLConnection) + bỏ lệnh đọc dư qua Hibernate |
| [B3-atomic](B3-atomic/) | `94f5a33` | + 2 Order × 1 CPU, 2 Inventory × 0,5 CPU (tổng vẫn 3 CPU / 1.536 MiB) |

| Bước | rest xác nhận/s 20/100/200 | mono cùng đợt 20/100/200 | CPU % order / inventory a+b / order_db ở 20/100/200 VU |
|---|---|---|---|
| B0 | 117.9 / 180.5 / 216.6 | 365.7 / 495.5 / 634.7 | 100 / 28+27 / 23 · 100 / 22+19 / 28 · 100 / 19+15 / 30 |
| B1 | 87.4 / 125.8 / 157.5 | 388.8 / 464.4 / 601.6 | 100 / 18+19 / 16 · 100 / 21+19 / 22 · 100 / 18+18 / 22 |
| B1b | 103.8 / 166.3 / 207.8 | 428.6 / 536.5 / 739.3 | 100 / 24+27 / 18 · 100 / 21+24 / 28 · 100 / 27+27 / 31 |
| B2 | 270.6 / 394.4 / 464.2 | 438.9 / 514.2 / 635.5 | 100 / 37+40 / 33 · 100 / 27+28 / 41 · 100 / 20+20 / 45 |
| B3 | 351.4 / 573.1 / 667.7 | 438.8 / 516.2 / 626.0 | 73+60 / 50+50 / 38 · 45+39 / 50+50 / 59 · 42+41 / 50+44 / 64 |

| Bước | mono CPU % mono-a + mono-b / mono-db ở 20/100/200 VU |
|---|---|
| B0 | 150+150 / 60 · 124+150 / 71 · 62+150 / 82 |
| B1 | 150+150 / 65 · 150+150 / 76 · 150+150 / 91 |
| B1b | 150+150 / 65 · 150+145 / 75 · 150+69 / 87 |
| B2 | 150+150 / 64 · 150+68 / 72 · 150+65 / 80 |
| B3 | 150+150 / 67 · 150+75 / 71 · 150+64 / 84 |

- **B0.** Order chạm 100% của 1 CPU ở cả ba mức VU. Inventory và order_db còn dư. Giả thuyết H1 đúng.
- **B1 và B1b làm chậm đi.** Pool kết nối không bớt CPU cho Order. `java.net.http` giảm 26–30%. Apache HttpClient 5 thấp hơn B0, nhưng khoảng min–max chồng lên B0. Trong cùng các đợt đó, mốc monolith lại tăng, nên mức giảm không do máy chậm đi. Giả thuyết H2 sai, nên đã hoàn tác về HttpURLConnection trước B2.
- **B2 tăng lớn nhất.** Bỏ lệnh SELECT theo khóa (Hibernate) trước INSERT và bỏ giao dịch đọc lại `get()` (Hibernate nạp order, product, items). Kết quả tăng ×2,1–2,3. Order vẫn 100% CPU, vì phần tốn CPU là lớp ORM chứ không phải lượt mạng tới DB. JSON không đổi: [so sánh trước/sau](B2-json-contract/).
- **B3.** Order hết bão hòa (39–73% mỗi node). Inventory chạm trần 0,5 CPU nên trở thành giới hạn mới. order_db lên 59–64%. Biến thể tùy chọn "order_db 2 CPU" không chạy, vì order_db chưa phải giới hạn.

Ở B3 đợt ablation, 200 VU đạt 667,7 xác nhận/s. Chiến dịch đầy đủ ngay sau đó, cùng mã và cấu hình, đo được 560,1 (min–max 508,5–596,0). Hai số đều là số đo thật. Chênh lệch giữa hai đợt cho thấy độ dao động ngắn hạn của phép đo 10 giây. Số dùng để báo cáo hiện là số khi đã nóng ([ở trên](#ablation-khi-jvm-đã-nóng-số-chính)).

## Chiến dịch đầy đủ ở cấu hình B3 (lượt 10 giây)

Chiến dịch này dùng giao thức lạnh như mục lịch sử ở trên. Nó vẫn là phép đo duy nhất phủ cả 4 chế độ và 3 mức VU, và là nguồn của số liệu đối soát (72 lượt, 0 sai lệch). Không đặt các số thông lượng ở đây cạnh số khi đã nóng.

[full/](full/): 4 chế độ × 3 VU × 3 lượt × 2 kiến trúc = 72 lượt độc lập và 8 lượt làm nóng. Tổng 323.406 yêu cầu HTTP, cả 72 lượt đều qua đối soát.

| Chế độ | VU | Kiến trúc | HTTP/s | Chấp nhận/s | Xác nhận/s (min–max) | HTTP p50/p95/p99 (ms) | HTTP ngoài 2xx | Tổng xác nhận / yêu cầu |
|---|---:|---|---:|---:|---:|---:|---:|---:|
| ATOMIC | 20 | mono | 482.8 | 482.8 | 482.8 (360.3–502.2) | 44/92/134 | 0.00% | 13531 / 13531 |
| ATOMIC | 20 | rest | 251.8 | 251.8 | 251.8 (177.1–337.1) | 89/188/202 | 0.00% | 7689 / 7689 |
| ATOMIC | 100 | mono | 505.0 | 505.0 | 505.0 (499.1–573.0) | 62/691/909 | 0.00% | 16126 / 16126 |
| ATOMIC | 100 | rest | 473.9 | 473.9 | 473.9 (426.1–508.7) | 105/614/961 | 0.00% | 14435 / 14435 |
| ATOMIC | 200 | mono | 666.0 | 666.0 | 666.0 (601.4–734.7) | 27/1100/1506 | 0.00% | 20590 / 20590 |
| ATOMIC | 200 | rest | 560.1 | 560.1 | 560.1 (508.5–596.0) | 109/1301/1999 | 0.00% | 17347 / 17347 |
| PESSIMISTIC | 20 | mono | 556.4 | 556.4 | 556.4 (374.7–556.6) | 42/89/102 | 0.00% | 14954 / 14954 |
| PESSIMISTIC | 20 | rest | 280.7 | 280.7 | 280.7 (203.2–345.7) | 85/112/196 | 0.00% | 8331 / 8331 |
| PESSIMISTIC | 100 | mono | 612.8 | 612.8 | 612.8 (561.9–683.8) | 43/578/798 | 0.00% | 18927 / 18927 |
| PESSIMISTIC | 100 | rest | 466.7 | 466.7 | 466.7 (435.2–499.4) | 104/695/1001 | 0.00% | 14562 / 14562 |
| PESSIMISTIC | 200 | mono | 807.1 | 807.1 | 807.1 (719.5–849.1) | 19/905/1283 | 0.00% | 24302 / 24302 |
| PESSIMISTIC | 200 | rest | 557.2 | 557.2 | 557.2 (516.5–597.9) | 104/1308/1990 | 0.00% | 17522 / 17522 |
| OPTIMISTIC | 20 | mono | 388.3 | 384.3 | 384.3 (271.0–412.3) | 22/130/178 | 1.06% | 10730 / 10845 |
| OPTIMISTIC | 20 | rest | 247.5 | 247.2 | 247.2 (176.9–311.0) | 94/109/193 | 0.19% | 7404 / 7418 |
| OPTIMISTIC | 100 | mono | 493.8 | 441.4 | 441.4 (400.6–504.8) | 65/698/988 | 10.85% | 13789 / 15467 |
| OPTIMISTIC | 100 | rest | 464.1 | 409.6 | 409.6 (386.0–444.1) | 187/501/711 | 11.63% | 12707 / 14380 |
| OPTIMISTIC | 200 | mono | 629.1 | 556.9 | 556.9 (508.9–591.4) | 76/1191/1604 | 11.53% | 17181 / 19420 |
| OPTIMISTIC | 200 | rest | 525.9 | 463.2 | 463.2 (411.2–469.5) | 189/1198/1801 | 11.73% | 14107 / 15981 |
| REDIS | 20 | mono | 236.0 | 236.0 | 236.0 (165.0–272.0) | 92/174/190 | 0.00% | 6773 / 6773 |
| REDIS | 20 | rest | 209.6 | 209.6 | 209.6 (139.1–229.5) | 95/203/297 | 0.00% | 5844 / 5844 |
| REDIS | 100 | mono | 302.7 | 302.4 | 302.4 (282.2–330.7) | 219/980/1469 | 0.13% | 9448 / 9460 |
| REDIS | 100 | rest | 259.7 | 259.7 | 259.7 (247.9–291.1) | 279/1000/1684 | 0.00% | 8256 / 8256 |
| REDIS | 200 | mono | 398.6 | 390.9 | 390.9 (360.3–434.1) | 189/1690/2117 | 1.97% | 12419 / 12668 |
| REDIS | 200 | rest | 263.0 | 263.0 | 263.0 (261.0–279.3) | 417/2383/4438 | 0.00% | 8578 / 8578 |

| Kiến trúc | Mã HTTP, tổng các lượt | Trạng thái đã lưu | Số HTTP 202 | Từ 202 tới kết thúc p50/p95/max (ms) |
|---|---|---|---|
| mono | 201=178770, 409=4293 | SUCCESS=178770 | 0 | không có mẫu |
| rest | 201=136774, 202=8, 409=3561 | CONFIRMED=136782, REJECTED=3561 | 8 | 108/511/511 |

| Chế độ | VU | Kiến trúc | CPU % của 1 lõi, trung vị theo giây (trung vị 3 lượt) |
|---|---:|---|---|
| ATOMIC | 20 | mono | mono-a 150, mono-b 150, mono-db 66, mono-redis 0 |
| ATOMIC | 20 | rest | order-a 65, order-b 66, inventory-a 50, inventory-b 50, order-db 31, inventory-db 21, dist-redis 0 |
| ATOMIC | 100 | mono | mono-a 150, mono-b 148, mono-db 75, mono-redis 0 |
| ATOMIC | 100 | rest | order-a 58, order-b 68, inventory-a 50, inventory-b 50, order-db 54, inventory-db 32, dist-redis 0 |
| ATOMIC | 200 | mono | mono-a 150, mono-b 66, mono-db 88, mono-redis 0 |
| ATOMIC | 200 | rest | order-a 39, order-b 39, inventory-a 50, inventory-b 49, order-db 60, inventory-db 32, dist-redis 0 |
| PESSIMISTIC | 20 | mono | mono-a 150, mono-b 150, mono-db 76, mono-redis 0 |
| PESSIMISTIC | 20 | rest | order-a 60, order-b 64, inventory-a 50, inventory-b 50, order-db 35, inventory-db 23, dist-redis 0 |
| PESSIMISTIC | 100 | mono | mono-a 150, mono-b 120, mono-db 78, mono-redis 0 |
| PESSIMISTIC | 100 | rest | order-a 48, order-b 53, inventory-a 50, inventory-b 50, order-db 47, inventory-db 33, dist-redis 0 |
| PESSIMISTIC | 200 | mono | mono-a 150, mono-b 68, mono-db 96, mono-redis 0 |
| PESSIMISTIC | 200 | rest | order-a 38, order-b 38, inventory-a 50, inventory-b 50, order-db 54, inventory-db 36, dist-redis 0 |
| OPTIMISTIC | 20 | mono | mono-a 150, mono-b 150, mono-db 59, mono-redis 0 |
| OPTIMISTIC | 20 | rest | order-a 55, order-b 54, inventory-a 50, inventory-b 50, order-db 32, inventory-db 20, dist-redis 0 |
| OPTIMISTIC | 100 | mono | mono-a 105, mono-b 150, mono-db 67, mono-redis 0 |
| OPTIMISTIC | 100 | rest | order-a 58, order-b 64, inventory-a 50, inventory-b 50, order-db 48, inventory-db 35, dist-redis 0 |
| OPTIMISTIC | 200 | mono | mono-a 63, mono-b 150, mono-db 80, mono-redis 0 |
| OPTIMISTIC | 200 | rest | order-a 39, order-b 39, inventory-a 50, inventory-b 50, order-db 55, inventory-db 35, dist-redis 0 |
| REDIS | 20 | mono | mono-a 150, mono-b 150, mono-db 46, mono-redis 9 |
| REDIS | 20 | rest | order-a 56, order-b 60, inventory-a 50, inventory-b 50, order-db 26, inventory-db 18, dist-redis 5 |
| REDIS | 100 | mono | mono-a 150, mono-b 150, mono-db 54, mono-redis 13 |
| REDIS | 100 | rest | order-a 48, order-b 47, inventory-a 50, inventory-b 50, order-db 28, inventory-db 18, dist-redis 9 |
| REDIS | 200 | mono | mono-a 150, mono-b 148, mono-db 60, mono-redis 14 |
| REDIS | 200 | rest | order-a 25, order-b 25, inventory-a 50, inventory-b 50, order-db 30, inventory-db 19, dist-redis 10 |

## Vì sao một JVM monolith dùng ít CPU

Ở 100–200 VU, thường chỉ một JVM monolith chạm trần 150%, JVM còn lại ở 60–75%. [Điều tra riêng](mono-investigation/README.md) cho thấy k6 chia đều request. JVM bị kẹt chờ pool 10 kết nối và giữ mỗi kết nối lâu gấp khoảng 4 lần JVM kia. Khóa dòng PostgreSQL không phải giới hạn, và khoảng một phần tư CPU của JVM vẫn dùng cho JIT. Vì hai kiến trúc không cùng bão hòa CPU, tài liệu không ghi tỷ số giữa chúng, chỉ ghi số tuyệt đối.

Đây là hiện tượng của lượt ngắn, khi JVM còn lạnh. Khi đã làm nóng đủ, cả hai JVM đều dùng 133–150% CPU (xem [lượt dài](#lượt-dài-ở-atomic-200-vu)).

Trong đợt B3 và chiến dịch đầy đủ, trên máy có trình duyệt của người dùng chạy song song (khoảng 0,3–0,4 của một trong 12 luồng). Mốc monolith B3 không đổi so với B2 (438,8 so với 438,9 ở 20 VU).

## Lượt dài ở ATOMIC 200 VU

Lý do: lượt 10 giây cho số khác nhau giữa các đợt (667,7 ở ablation B3 so với 560,1 ở chiến dịch đầy đủ), và JIT vẫn chiếm khoảng 25% CPU sau 15 giây làm nóng. Cấu hình B3, cùng máy. Mỗi lượt đo 60 giây, 5 lượt mỗi kiến trúc, xen kẽ mono và rest, làm nóng ở 200 VU. Mọi lượt đều qua đối soát của `run.py`. Tồn kho không phải giới hạn: tồn đầu 100.000 mỗi SKU. Lượt bán nhiều nhất là lượt làm nóng 300 giây của monolith, khoảng 8.300 mỗi SKU. Mọi phản hồi đều là 201/202.

```bash
python3 -B load-test/benchmark/run.py DIR --modes ATOMIC --vus 200 --reps 5 --seconds 60 --warmup-seconds 60 --warmup-vus 200
```

**Làm nóng 60 giây** ([long-atomic-200/](long-atomic-200/)). Số không ổn định. Thông lượng tăng đều qua các lượt ở cả hai kiến trúc, vì JVM và cache tiếp tục nóng lên trong vài phút đầu chịu tải:

| Lượt | Chế độ | Kiến trúc | Xác nhận/s | HTTP p50/p95 (ms) | CPU % của 1 lõi, trung vị theo giây |
|---|---|---|---:|---:|---|
| làm nóng | ATOMIC | mono | 338,8 | 393/1879 | mono-a 150, mono-b 150, mono-db 59 |
| làm nóng | ATOMIC | rest | 239,3 | 299/2907 | order-a 63, order-b 62, inventory-a 50, inventory-b 50, order-db 30, inventory-db 21 |
| 1 | ATOMIC | mono | 555,2 | 22/1315 | mono-a 60, mono-b 150, mono-db 76 |
| 1 | ATOMIC | rest | 487,0 | 183/1504 | order-a 36, order-b 37, inventory-a 50, inventory-b 50, order-db 52, inventory-db 31 |
| 2 | ATOMIC | rest | 634,8 | 105/1109 | order-a 44, order-b 43, inventory-a 50, inventory-b 50, order-db 63, inventory-db 38 |
| 2 | ATOMIC | mono | 825,2 | 11/901 | mono-a 72, mono-b 150, mono-db 99 |
| 3 | ATOMIC | mono | 1582,5 | 13/487 | mono-a 131, mono-b 150, mono-db 185 |
| 3 | ATOMIC | rest | 958,0 | 117/684 | order-a 61, order-b 61, inventory-a 49, inventory-b 38, order-db 98, inventory-db 49 |
| 4 | ATOMIC | rest | 1089,5 | 115/500 | order-a 65, order-b 67, inventory-a 39, inventory-b 39, order-db 99, inventory-db 55 |
| 4 | ATOMIC | mono | 1697,5 | 21/435 | mono-a 150, mono-b 135, mono-db 188 |
| 5 | ATOMIC | mono | 1760,4 | 35/406 | mono-a 150, mono-b 137, mono-db 192 |
| 5 | ATOMIC | rest | 926,0 | 127/600 | order-a 55, order-b 55, inventory-a 32, inventory-b 33, order-db 99, inventory-db 47 |

Rest: 926,0 (487,0–1089,5, rộng 65% trung vị). Mono: 1582,5 (555,2–1760,4, rộng 76% trung vị). Khoảng min–max rộng hơn lượt 10 giây, nhưng do xu hướng tăng, không phải nhiễu ngẫu nhiên.

**Làm nóng 300 giây** ([long-atomic-200-warm300/](long-atomic-200-warm300/)). Đây là đợt thêm, không có trong yêu cầu ban đầu. Đợt này chạy để kiểm tra số có đứng lại sau khi làm nóng đủ hay không. Trong đợt này, trình duyệt của người dùng được mở lại trên máy đo (từ đầu đợt). Cấu hình B3 được đo lại với trình duyệt đóng trong [long-ablation/B3](long-ablation/README.md): 1.108,3 (999,3–1.141,0), monolith 1.852,5.

| Lượt | Chế độ | Kiến trúc | Xác nhận/s | HTTP p50/p95 (ms) | CPU % của 1 lõi, trung vị theo giây |
|---|---|---|---:|---:|---|
| làm nóng | ATOMIC | mono | 885,1 | 35/989 | mono-a 116, mono-b 150, mono-db 90 |
| làm nóng | ATOMIC | rest | 631,6 | 102/1297 | order-a 49, order-b 50, inventory-a 50, inventory-b 39, order-db 58, inventory-db 36 |
| 1 | ATOMIC | mono | 1606,1 | 36/462 | mono-a 149, mono-b 136, mono-db 189 |
| 1 | ATOMIC | rest | 995,1 | 103/602 | order-a 64, order-b 64, inventory-a 37, inventory-b 41, order-db 99, inventory-db 53 |
| 2 | ATOMIC | rest | 1145,9 | 109/488 | order-a 66, order-b 66, inventory-a 37, inventory-b 38, order-db 99, inventory-db 56 |
| 2 | ATOMIC | mono | 1747,6 | 20/421 | mono-a 150, mono-b 134, mono-db 190 |
| 3 | ATOMIC | mono | 1723,0 | 25/426 | mono-a 150, mono-b 135, mono-db 191 |
| 3 | ATOMIC | rest | 949,0 | 106/601 | order-a 57, order-b 57, inventory-a 33, inventory-b 33, order-db 99, inventory-db 48 |
| 4 | ATOMIC | rest | 1024,4 | 106/578 | order-a 58, order-b 57, inventory-a 33, inventory-b 33, order-db 99, inventory-db 50 |
| 4 | ATOMIC | mono | 1834,7 | 13/404 | mono-a 150, mono-b 133, mono-db 191 |
| 5 | ATOMIC | mono | 1736,7 | 61/399 | mono-a 150, mono-b 138, mono-db 193 |
| 5 | ATOMIC | rest | 1070,5 | 102/515 | order-a 64, order-b 63, inventory-a 36, inventory-b 36, order-db 99, inventory-db 54 |

Rest: 1024,4 (949,0–1145,9, rộng 19% trung vị). Mono: 1736,7 (1606,1–1834,7, rộng 13% trung vị). So sánh, lượt 10 giây của chiến dịch đầy đủ ở ATOMIC 200 VU: rest 560,1 (508,5–596,0, rộng 16% trung vị), mono 666,0 (601,4–734,7, rộng 20% trung vị).

Khi đã nóng, giới hạn chuyển sang PostgreSQL ở cả hai phía. order_db ở 99% của 1 CPU, mono-db ở khoảng 190% của 2 CPU. Order chỉ dùng 57–66% mỗi node, Inventory 33–41%. Hai JVM monolith đều ở 133–150%, nên hiện tượng một JVM kẹt ở pool trong [điều tra monolith](mono-investigation/README.md) là hiện tượng của lượt ngắn, khi JVM còn lạnh. Hai DB có ngân sách khác nhau (1 CPU so với 2 CPU), nên tỷ số giữa hai kiến trúc ở trạng thái này phản ánh cách chia CPU cho DB, không phải chi phí của kiến trúc.

Mọi số 10 giây trong thư mục này, gồm B0–B3 và chiến dịch đầy đủ, đo khi JVM chưa nóng hẳn. So sánh trước/sau giữa các bước vẫn hợp lệ vì cùng một quy trình đo. Không nên đặt các số đó cạnh số của lượt dài.

**Phụ: monolith PESSIMISTIC 200 VU, làm nóng 60 giây** ([long-pessimistic-200-mono/](long-pessimistic-200-mono/)):

| Lượt | Chế độ | Kiến trúc | Xác nhận/s | HTTP p50/p95 (ms) | CPU % của 1 lõi, trung vị theo giây |
|---|---|---|---:|---:|---|
| làm nóng | PESSIMISTIC | mono | 414,7 | 350/1447 | mono-a 150, mono-b 150, mono-db 65 |
| 1 | PESSIMISTIC | mono | 595,2 | 28/1275 | mono-a 150, mono-b 60, mono-db 79 |
| 2 | PESSIMISTIC | mono | 894,2 | 11/826 | mono-a 150, mono-b 74, mono-db 104 |
| 3 | PESSIMISTIC | mono | 1604,6 | 25/475 | mono-a 150, mono-b 132, mono-db 194 |
| 4 | PESSIMISTIC | mono | 1854,2 | 52/384 | mono-a 148, mono-b 139, mono-db 200 |
| 5 | PESSIMISTIC | mono | 1811,1 | 47/395 | mono-a 142, mono-b 142, mono-db 200 |

PESSIMISTIC: 1604,6 (595,2–1854,2, rộng 78% trung vị). ATOMIC đo cùng quy trình: 1582,5 (555,2–1760,4, rộng 76% trung vị). Cùng vị trí lượt, PESSIMISTIC cao hơn ATOMIC 1–9% ở lượt 3–5 (1.604,6/1.854,2/1.811,1 so với 1.582,5/1.697,5/1.760,4), nằm trong độ dao động giữa các lượt. Cả hai đều bị giới hạn bởi mono-db (185–200%). Lượt dài không cho thấy khoảng cách rõ như 807 so với 666 ở lượt 10 giây.

## Tệp

Mỗi thư mục `MODE-VU-LẦN-KIẾN_TRÚC` có `summary.json`, `result.json` và `cpu.json` (chuỗi CPU theo giây cho từng container). Mỗi thư mục bước có `results.json` (số đo và kết quả đối soát của mọi lượt) và `environment.json`. Mẫu k6 thô và ảnh chụp SQL (`*.xz`) của 72 lượt độc lập trong `full/` không lưu trong Git. Chúng được đóng gói thành `raw-samples-full.tar` (khoảng 43 MB) để đính kèm GitHub Release. Đối chiếu bằng `full/raw-files.sha256` sau khi giải nén vào thư mục này. Mẫu thô của các đợt ablation và các lượt dài, gồm `long-ablation/`, chỉ được giữ trên máy đo. `full/application.sha256` ghi checksum mã ứng dụng tại commit đo.
