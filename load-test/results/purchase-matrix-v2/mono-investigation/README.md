# Vì sao hai JVM monolith dùng CPU lệch nhau ở 100–200 VU

> **Phạm vi:** phép đo này dùng lượt ngắn (làm nóng 15 giây, đo 10 giây), giống chiến dịch 10 giây. [Lượt dài](../README.md#lượt-dài-ở-atomic-200-vu) cho thấy sau khoảng 4–5 phút chịu tải, cả hai JVM đều dùng 133–150% CPU và mono-db chạm khoảng 190% của 2 CPU. Hiện tượng một JVM kẹt ở pool là đặc điểm của JVM còn lạnh.

Thư mục này chỉ chứa phép đo. Mã và cấu hình monolith (`monolith-v1`) không đổi. Phép đo dùng cùng compose, cách reset và `purchase.js` như `run.py`, chế độ ATOMIC, làm nóng 15 giây ở 100 VU rồi chạy 10 giây ở mỗi mức VU. Chạy ngày 2026-12-05, trên cùng máy với chiến dịch v2, không có lượt đo nào khác chạy đồng thời.

- [`investigate_mono.py`](../../../benchmark/investigate_mono.py) chỉ đổi một chỗ trong `purchase.js`: gắn tag URL đích cho từng mẫu k6. Script đọc actuator của từng JVM trước và sau lượt chạy, lấy Hikari mỗi giây, CPU cgroup mỗi giây và `pg_stat_activity` của mono-db hai lần mỗi giây. Kết quả nằm trong `ATOMIC-*/summary-investigation.json` và `series.json`.
- [`threads.sh`](threads.sh) đọc CPU của từng luồng JVM từ `/proc/1/task/*/stat`, vì image JRE không có `jstack`. Số liệu trước và sau một cửa sổ 200 VU nằm trong `threads-*.txt`.

## Kết quả

**1. k6 chia đều request.** Đếm theo tag URL đích:

| VU | mono-a | mono-b |
|---:|---:|---:|
| 20 | 1.588 | 1.588 |
| 100 | 2.263 | 2.263 |
| 200 | 2.381 | 2.381 |

Actuator `http.server.requests` của từng JVM cho đúng các số này.

**2. Một JVM bị kẹt ở pool kết nối, JVM kia thì không.** Hikari có 10 kết nối mỗi JVM (giá trị mặc định).

| VU | JVM | Thời gian xử lý TB (ms) | Chờ lấy kết nối TB (ms) | Giữ kết nối TB (ms) | Luồng chờ kết nối (trung vị theo giây) | Kết nối đang dùng | k6 p50 (ms) |
|---:|---|---:|---:|---:|---:|---:|---:|
| 20 | mono-a | 16,4 | 0,0 | 3,25 | 0 | 2 | 30 |
| 20 | mono-b | 69,5 | 1,5 | 15,15 | 0 | 8 | 96 |
| 100 | mono-a | 28,2 | 3,7 | 3,70 | 0 | 4 | 32 |
| 100 | mono-b | 374,9 | 108,1 | 13,40 | 76 | 10 | 364 |
| 200 | mono-a | 30,1 | 5,1 | 3,34 | 0 | 4 | 25 |
| 200 | mono-b | 780,8 | 242,1 | 13,19 | 176 | 10 | 753 |

Cùng số request và cùng loại giao dịch, nhưng mono-b giữ mỗi kết nối lâu gấp khoảng 4 lần. Ở 200 VU, 176 luồng của mono-b xếp hàng chờ kết nối. Vì k6 chạy vòng kín và chia request luân phiên theo số thứ tự, phần lớn VU bị giữ ở JVM chậm. Thông lượng của cả hệ vì thế bị JVM chậm quyết định, còn JVM nhanh nhận ít việc hơn sức nó. Trong chiến dịch đầy đủ, ở 200 VU, 10/12 lượt monolith có một JVM dưới 140% CPU: 3 lượt là mono-a, 7 lượt là mono-b. JVM bị kẹt thay đổi giữa các lượt, nên đây là hiện tượng phát sinh khi chạy chứ không cố định theo instance.

**3. Không phải giới hạn bởi khóa dòng.** Số phiên trung bình theo trạng thái trong `pg_stat_activity` ở 200 VU, với 20 kết nối của hai JVM:

| JVM | idle in transaction, chờ client (ClientRead) | idle | Chờ khóa (Lock: transactionid / tuple) |
|---|---:|---:|---:|
| mono-a | 1,30 (+0,39 không chờ) | 7,61 | 0,04 |
| mono-b | 5,39 | 3,70 | 0,83 + 0,09 |

Phần lớn thời gian kết nối của mono-b ở trạng thái "idle in transaction": PostgreSQL đang chờ JVM gửi lệnh tiếp theo trong một giao dịch đang mở. Lúc nào cũng chỉ có dưới một phiên chờ khóa dòng. Giao dịch ATOMIC (UPDATE tồn trước, rồi INSERT đơn trong cùng giao dịch) không bị giới hạn bởi khóa trong PostgreSQL. Nó bị giới hạn bởi tốc độ JVM xử lý giữa các lệnh trong lúc vẫn giữ kết nối. mono-db chỉ ở 70–82% CPU.

**4. Một phần tư CPU của JVM vẫn dành cho JIT sau khi làm nóng.** CPU theo nhóm luồng trong một cửa sổ 200 VU, khoảng 10 giây, sau khi đã làm nóng 15 giây ở 100 VU:

| Nhóm luồng | mono-a | mono-b |
|---|---:|---:|
| Luồng request Tomcat (`http-nio-8080-exec`) | 10,99 s (72,8%) | 11,13 s (75,1%) |
| C2 compiler | 2,45 s (16,2%) | 1,97 s (13,3%) |
| C1 compiler | 1,30 s (8,6%) | 1,27 s (8,6%) |
| Tổng | 15,09 s | 14,82 s |

Khi không có tải, mỗi JVM chỉ dùng khoảng 3% CPU. Dưới tải, cả hai JVM chạm trần 1,5 CPU, nhưng khoảng 22–25% dành cho biên dịch JIT. Trong một container bị giới hạn CPU, luồng biên dịch tranh CPU với luồng đang giữ giao dịch, làm thời gian giữ kết nối dài ra. Phép đo này không tách được JIT có phải nguyên nhân khiến chỉ một JVM bị kẹt hay không.

## Kết luận

Tỷ số 1,19× (666,0 / 560,1 xác nhận/s ở ATOMIC 200 VU) **không phải** so sánh hai hệ cùng bão hòa CPU:

- **Monolith:** ở 100–200 VU, thông lượng bị giới hạn bởi một JVM. JVM đó kẹt ở pool 10 kết nối và giữ kết nối lâu. JVM còn lại thường còn dư CPU. Đồng thời khoảng một phần tư CPU vẫn dùng cho JIT. Khóa dòng PostgreSQL và CPU của mono-db không phải giới hạn.
- **Hai dịch vụ (cấu hình B3):** Inventory chạm trần 2 × 0,5 CPU, Order chỉ dùng 25–68% mỗi node.

Vì vậy tài liệu chỉ ghi số tuyệt đối của hai bên và bỏ tỷ số.
