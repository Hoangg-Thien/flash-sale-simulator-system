# Đo hiệu năng mua hàng

So sánh monolith tại tag `monolith-v1^{commit}=3ae96ef` với Order, hai bản sao Inventory và hai PostgreSQL. Kịch bản đo gọi API mua thật bằng HTTP trên mạng Docker, bao gồm chi phí REST giữa hai dịch vụ. Chỉ một kiến trúc nhận tải tại một thời điểm.

## Điều kiện đo

- Hai JVM monolith, mỗi JVM giới hạn 1,5 CPU / 768 MiB. Hai JVM Order (`order-a`, `order-b`, dùng chung order_db, k6 gửi luân phiên như với monolith), mỗi JVM 1 CPU / 512 MiB. Hai JVM Inventory, mỗi JVM 0,5 CPU / 256 MiB. Tổng ngân sách JVM mỗi kiến trúc là 3 CPU / 1.536 MiB. Chiến dịch đầu ([`purchase-matrix/`](../../load-test/results/purchase-matrix/)) chia cùng ngân sách thành 1 Order × 1 CPU và 2 Inventory × 1 CPU. Order khi đó bão hòa CPU, xem [ablation](../../load-test/results/purchase-matrix-v2/README.md).
- Monolith dùng PostgreSQL với 2 CPU / 1.024 MiB. Hai DB dịch vụ mỗi DB 1 CPU / 512 MiB. Mỗi kiến trúc dùng một Redis 0,5 CPU / 128 MiB. k6 chạy trên cùng host. Không có lớp cân bằng tải bổ sung.
- Trước mỗi chế độ, tạo lại container của **cả hai** kiến trúc. Làm nóng riêng mỗi kiến trúc 15 giây tại 100 VU. Trước **từng lượt**, đặt lại PostgreSQL, bộ sinh ID và Redis của kiến trúc đang đo. Kho có 32 SKU, mỗi SKU 100.000 đơn vị. Mỗi request có khóa riêng, mua một đơn vị, phân phối tuần tự đều theo SKU.
- Mỗi tổ hợp chạy ba lượt 10 giây ở 20/100/200 VU, dùng vòng kín constant-vus. Đảo thứ tự hai kiến trúc ở lượt thứ hai. Cho phép 45 giây để hoàn tất request cuối. Bộ sinh tải trên cùng máy, kết nối qua bridge có chi phí thực nhưng không mô phỏng WAN.
- Lưu mẫu k6 JSON nén, summary, snapshot SQL, kết quả từng lượt và thông số máy. Mỗi phản hồi được nối theo khóa gửi, ID trả về và trạng thái cuối trong DB. Đợi tối đa 90 giây cho backlog sau tải. Đối soát lỗi hoặc còn PENDING làm script dừng trước khi reset dữ liệu tiếp theo.
- Trong lúc k6 chạy, `run.py` đọc `usage_usec` (cgroup v2) của từng container mỗi giây và lưu `cpu.json` cho từng lượt. 100% tương ứng một CPU đầy.
- HTTP/s đếm mọi phản hồi. Chấp nhận/s đếm HTTP 200, 201, 202 chia cho khoảng từ lúc gửi request đầu đến phản hồi cuối. Xác nhận/s dùng số đơn SUCCESS hoặc CONFIRMED đã commit, chia cho khoảng từ request đầu đến mốc muộn hơn giữa phản hồi cuối và commit cuối. Báo cáo HTTP ngoài 2xx gồm cả từ chối nghiệp vụ. Thống kê `http_req_duration` của k6 đo gửi, chờ và nhận, không gồm thiết lập kết nối. `purchase_wall_ms` ghi thêm thời gian nhìn từ client.
- Khoảng từ HTTP 202 đến completed_at dùng đồng hồ của k6 và PostgreSQL trên cùng máy, làm tròn về 0 nếu đơn đã kết thúc trước khi client nhận phản hồi. Không có 202 thì không có mẫu cho thống kê này. Độ trễ khôi phục sau sự cố được đo riêng trong [diễn tập phục hồi](../KIEM_THU_DO_TIN_CAY.md).
- Bảng dùng trung vị của ba tốc độ và trung vị của ba phân vị từng lượt. Khoảng min–max ở cột xác nhận/s cho biết độ dao động. Tỷ lệ lỗi và tổng số đơn dùng tổng của ba lượt. Đây là phép đo ngắn trên một máy, thứ tự VU tăng dần và JIT/cache có thể còn thay đổi. Kết quả không dự báo công suất ổn định dài hạn, độ trễ mạng liên vùng hoặc thông lượng dưới luồng đến cố định.

## Tái hiện

```bash
bash load-test/benchmark/prepare.sh
python3 -B load-test/benchmark/run.py /tmp/ket-qua-mua-hang
python3 load-test/benchmark/report.py /tmp/ket-qua-mua-hang
python3 load-test/benchmark/archive.py /tmp/ket-qua-mua-hang
```

Chạy từ gốc repo, dùng thư mục kết quả mới cho mỗi chiến dịch. Có thể tăng `--seconds` để đo dài hơn. `--modes ATOMIC` và `--archs rest` giới hạn chế độ và kiến trúc, ví dụ khi chạy ablation. `--vus`, `--reps`, `--warmup-seconds` và `--warmup-vus` đổi mức tải, số lượt và lượt làm nóng. `--compose` chọn tệp Compose khác, ví dụ `compose-1order.yml` cho topology 1 Order của B0/B2, với biến `ORDER_TAG` chọn image Order. Mặc định giữ quy trình cũ: 20/100/200 VU, 3 lượt, làm nóng 15 giây ở 100 VU. `report.py` lập bảng cho các tổ hợp có trong thư mục kết quả. Bản monolith được build từ `git archive` của tag. Hai dịch vụ được build từ mã nguồn đang làm việc. Lệnh chuẩn bị cần Maven, Java 21 và Docker BuildKit. Không chạy Maven, các diễn tập sự cố, hoặc tải khác đồng thời với benchmark. Sau khi đo, `archive.py` dùng Python 3.11 trở lên để tạo bản XZ cho từng lượt đo. Script giữ tệp gzip do k6 và công cụ đo tạo, rồi kiểm tra SHA-256 trên dữ liệu giải nén trước khi lưu bản XZ.

Lượt thăm dò ban đầu được giữ riêng vì JVM monolith đã được làm nóng lâu hơn sau khi đổi chế độ. [Ghi chú và số liệu tổng hợp của lượt thăm dò](../../load-test/results/purchase-pilot/README.md)

## Kết quả

### Khi JVM đã nóng (số chính)

ATOMIC 200 VU, làm nóng 300 giây ở 200 VU, rồi trung vị của 5 lượt 60 giây. Monolith chạy xen kẽ trong cùng phiên với từng bước. Cả 30 lượt đo đều qua đối soát.

| Bước của hai dịch vụ | Order + Inventory, xác nhận/s (min–max) | Monolith cùng phiên |
|---|---:|---:|
| B0: 1 Order, còn đọc Hibernate thừa | 586,6 (578,3–613,7) | 1.908,3 |
| B2: bỏ đọc Hibernate thừa, 1 Order | 1.047,1 (1.006,7–1.080,9) | 1.887,1 |
| B3: B2 và 2 Order | 1.108,3 (999,3–1.141,0) | 1.852,5 |

B0 → B3 gấp 1,89 lần. Khoảng 88% mức tăng đến từ B2. Order thứ hai thêm 61,2 đơn/s, nằm trong độ dao động, vì order_db đã dùng 99% của 1 CPU. Cả hai hệ khi nóng đều bị PostgreSQL giới hạn: order_db có 1 CPU, mono-db có 2 CPU (dùng khoảng 190%). Vì vậy tài liệu không ghi tỷ số giữa hai kiến trúc. [Ablation khi đã nóng](../../load-test/results/purchase-matrix-v2/long-ablation/README.md)

### Lịch sử: chiến dịch đầy đủ với lượt 10 giây

Bảng dưới đây dùng giao thức cũ: làm nóng 15 giây ở 100 VU, rồi 3 lượt 10 giây. JVM chưa nóng hẳn, nên thông lượng thấp hơn và mức tăng giữa các bước bị phóng đại (B0 → B3 gấp 3,08 lần ở giao thức này). Chiến dịch vẫn là nguồn của số liệu đối soát trên cả 4 chế độ và 3 mức VU.

Chiến dịch `purchase-matrix-v2/full`, mã tại `94f5a33` (cây giống `31fe795` sau khi viết lại lịch sử nhánh), chạy ngày 2026-12-05 trên AMD Ryzen 5 7535HS, Linux 7.0.0-44, Docker 29.10.0.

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
|---|---|---|---:|---|
| mono | 201=178770, 409=4293 | SUCCESS=178770 | 0 | không có mẫu |
| rest | 201=136774, 202=8, 409=3561 | CONFIRMED=136782, REJECTED=3561 | 8 | 108/511/511 |

Cả 72 lượt đo đều có số lượng bán vượt tồn bằng 0, chênh lệch `tồn đầu − lượng đã mua − tồn cuối` bằng 0 cho từng SKU, và không còn PENDING. Tổng 323.406 yêu cầu HTTP, trong đó 140.343 qua hai dịch vụ. 8 phản hồi 202 phía hai dịch vụ (REDIS, 200 VU) đều tới trạng thái cuối, chậm nhất 511 ms. Ở chế độ OPTIMISTIC, yêu cầu tranh cùng phiên bản có thể bị từ chối ngay cả khi còn hàng. Các phản hồi 409 của REDIS phía monolith cũng được tính vào tỷ lệ thất bại.

Monolith vẫn có trung vị xác nhận/giây cao hơn ở cả 12 tổ hợp. ATOMIC 200 VU: monolith 666,0, hai dịch vụ 560,1 (chiến dịch đầu: 663,9 và 212,2). Tài liệu không ghi tỷ số giữa hai kiến trúc, vì hai bên chưa cùng bão hòa CPU. Phía hai dịch vụ, Inventory chạm trần 2 × 0,5 CPU còn Order chỉ dùng 25–68% mỗi node. Phía monolith, ở 100–200 VU, thông lượng bị giới hạn bởi một JVM kẹt ở pool 10 kết nối, JVM kia thường còn dư CPU, và khoảng một phần tư CPU vẫn dùng cho JIT. Khóa dòng PostgreSQL không phải giới hạn. Các lượt 10 giây đo khi JVM chưa nóng hẳn. Số khi đã nóng ở mục trên thay cho các số này khi báo cáo thông lượng. [Lượt dài](../../load-test/results/purchase-matrix-v2/README.md#lượt-dài-ở-atomic-200-vu) · [Điều tra monolith](../../load-test/results/purchase-matrix-v2/mono-investigation/README.md) · [Số đo CPU từng container và các bước ablation](../../load-test/results/purchase-matrix-v2/README.md)

Phân tích nguyên nhân chênh lệch và các bước đo lại: [Kế hoạch cải thiện thông lượng](KE_HOACH_CAI_THIEN_THONG_LUONG.md).

### Các bước đã làm (ATOMIC, xác nhận/s ở 20/100/200 VU, đo trên cùng máy)

| Bước | Hai dịch vụ | Monolith cùng đợt |
|---|---|---|
| B0 · mã gốc | 117,9 / 180,5 / 216,6 | 365,7 / 495,5 / 634,7 |
| B1 · `java.net.http` có pool | 87,4 / 125,8 / 157,5 | 388,8 / 464,4 / 601,6 |
| B1b · Apache HttpClient 5 có pool | 103,8 / 166,3 / 207,8 | 428,6 / 536,5 / 739,3 |
| B2 · HttpURLConnection + bỏ lệnh đọc dư qua Hibernate | 270,6 / 394,4 / 464,2 | 438,9 / 514,2 / 635,5 |
| B3 · + 2 Order, chia lại CPU | 351,4 / 573,1 / 667,7 | 438,8 / 516,2 / 626,0 |

Pool kết nối không giúp, vì Order bị giới hạn bởi CPU chứ không bởi số kết nối. Đã hoàn tác B1/B1b. Bỏ các lệnh đọc dư qua Hibernate trong luồng mua (tìm đơn theo khóa trước khi INSERT, đọc lại cả đơn sau khi xong) đóng góp nhiều nhất. Phần tốn là CPU của lớp ORM trong Order, không phải số lượt đi tới DB. Chạy hai Order chuyển giới hạn sang Inventory.

[Bộ dữ liệu theo lượt](../../load-test/results/purchase-matrix-v2/full/) · [Số đo và kiểm tra DB của cả chiến dịch](../../load-test/results/purchase-matrix-v2/full/results.json) · [Hệ điều hành, CPU, RAM, Docker, JDK, k6 và image ID](../../load-test/results/purchase-matrix-v2/full/environment.json) · [Dấu vân tay mã ứng dụng](../../load-test/results/purchase-matrix-v2/full/application.sha256) · [Chiến dịch đầu (1 Order)](../../load-test/results/purchase-matrix/)

`purchase-matrix/application.sha256` của chiến dịch đầu ghi checksum theo byte trên máy chạy benchmark. Khi checkout với LF, 43/65 tệp khớp trực tiếp. Với 22 tệp còn lại, đổi LF thành CRLF trong bộ nhớ trước khi tính SHA-256 sẽ cho đúng checksum đã ghi.

Trong mỗi thư mục `MODE-VU-LẦN-KIẾN_TRÚC`, `samples.json.xz` là từng mẫu k6, `summary.json` chứa các phân vị, `database.json.xz` chứa các dòng nghiệp vụ sau khi xả backlog, `result.json` chứa phép đối soát cùng số đo dẫn xuất, và `cpu.json` (từ v2) chứa CPU theo giây. Với v2, Git lưu `summary.json`, `result.json` và `cpu.json` cho mọi lượt. Mẫu gốc `samples.json.xz` và ảnh chụp SQL `database.json.xz` của 72 lượt độc lập (`raw-samples-full.tar`, khoảng 43 MB) được phát hành dưới dạng tệp đính kèm GitHub Release, không lưu trong Git. `full/raw-files.sha256` ghi SHA-256 của từng tệp để đối chiếu sau khi tải về. Tệp `.xz` của các chiến dịch trước (`purchase-matrix/`, `atomic-lock-comparison/`, `redis-lock-baseline/`) cũng được chuyển sang GitHub Release (`raw-samples-v1.tar`), không lưu trong Git. Tải tại [Release `benchmark-data`](https://github.com/Hoangg-Thien/flash-sale-simulator-system/releases/tag/benchmark-data). Các bản gzip, dữ liệu thô của lượt làm nóng và log console do script tạo được giữ ở máy chạy. Ví dụ đọc mẫu gốc và tồn cuối cho lượt ATOMIC thứ nhất ở 200 VU:

```bash
cd load-test/results/purchase-matrix-v2
tar -xf raw-samples-full.tar            # tải từ GitHub Release
(cd full && sha256sum -c raw-files.sha256)
cd full/ATOMIC-200-1-rest
xz -dc samples.json.xz | head -n 4
xz -dc database.json.xz | jq '.inventory'
jq '{http,confirmed_rps,latency_ms,verification,balance_delta}' result.json
```
