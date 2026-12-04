# Flash Sale Platform — Tài liệu yêu cầu sản phẩm (PRD)

## 0. Thông tin tài liệu

| Mục | Nội dung |
| --- | --- |
| Sản phẩm | Flash Sale Platform |
| Phiên bản | 1.0 |
| Ngày | 04/12/2026 |
| Tác giả | Lê Viết Hoàng Thiên |
| Trạng thái | Đã triển khai kiến trúc Order + Inventory |

**Lịch sử thay đổi**

| Phiên bản | Ngày | Nội dung |
| --- | --- | --- |
| 1.0 | 04/12/2026 | Mô tả lại hệ thống đã xây dựng từ mã nguồn, migration, test và kết quả đo trong repo |

**Mục lục**

- [Flash Sale Platform — Tài liệu yêu cầu sản phẩm (PRD)](#flash-sale-platform--tài-liệu-yêu-cầu-sản-phẩm-prd)
  - [0. Thông tin tài liệu](#0-thông-tin-tài-liệu)
  - [1. Bối cảnh và vấn đề](#1-bối-cảnh-và-vấn-đề)
  - [2. Mục tiêu và ngoài mục tiêu](#2-mục-tiêu-và-ngoài-mục-tiêu)
    - [Mục tiêu](#mục-tiêu)
    - [Ngoài mục tiêu](#ngoài-mục-tiêu)
  - [3. Người dùng và tác nhân](#3-người-dùng-và-tác-nhân)
  - [4. User stories theo epic](#4-user-stories-theo-epic)
  - [5. Yêu cầu chức năng](#5-yêu-cầu-chức-năng)
    - [5.1 Bảng yêu cầu](#51-bảng-yêu-cầu)
    - [5.2 Tiêu chí chấp nhận cho các quy tắc cốt lõi](#52-tiêu-chí-chấp-nhận-cho-các-quy-tắc-cốt-lõi)
  - [6. Luồng nghiệp vụ và sơ đồ](#6-luồng-nghiệp-vụ-và-sơ-đồ)
    - [6.1 Use case tổng thể](#61-use-case-tổng-thể)
    - [6.2 Luồng đặt hàng](#62-luồng-đặt-hàng)
    - [6.3 Trừ kho theo chế độ khóa](#63-trừ-kho-theo-chế-độ-khóa)
    - [6.4 Đặt hàng một lần duy nhất với Idempotency-Key](#64-đặt-hàng-một-lần-duy-nhất-với-idempotency-key)
    - [6.5 Hết hàng](#65-hết-hàng)
    - [6.6 Chưa rõ kết quả và đối soát](#66-chưa-rõ-kết-quả-và-đối-soát)
    - [6.7 Hủy và hoàn kho, kể cả release đến trước reserve](#67-hủy-và-hoàn-kho-kể-cả-release-đến-trước-reserve)
    - [6.8 Chế độ REDIS: thứ tự khóa và transaction](#68-chế-độ-redis-thứ-tự-khóa-và-transaction)
    - [6.9 Vòng đời đơn hàng](#69-vòng-đời-đơn-hàng)
    - [6.10 Vòng đời giữ hàng (reservation)](#610-vòng-đời-giữ-hàng-reservation)
    - [6.11 Mô phỏng (simulation)](#611-mô-phỏng-simulation)
  - [7. Yêu cầu phi chức năng](#7-yêu-cầu-phi-chức-năng)
  - [8. Kết quả kiểm chứng](#8-kết-quả-kiểm-chứng)
    - [8.1 Tính đúng đắn](#81-tính-đúng-đắn)
    - [8.2 Hiệu năng](#82-hiệu-năng)
    - [8.3 Diễn giải](#83-diễn-giải)
    - [8.4 Lý do chọn ATOMIC làm mặc định](#84-lý-do-chọn-atomic-làm-mặc-định)
  - [9. Phạm vi và các giai đoạn](#9-phạm-vi-và-các-giai-đoạn)
  - [10. Giả định, ràng buộc, phụ thuộc](#10-giả-định-ràng-buộc-phụ-thuộc)
  - [11. Rủi ro và giảm thiểu](#11-rủi-ro-và-giảm-thiểu)
  - [12. Câu hỏi mở](#12-câu-hỏi-mở)
  - [13. Cân nhắc kỹ thuật](#13-cân-nhắc-kỹ-thuật)
  - [14. Phụ lục](#14-phụ-lục)
    - [14.1 Thuật ngữ](#141-thuật-ngữ)
    - [14.2 Bảng trạng thái](#142-bảng-trạng-thái)
    - [14.3 ERD](#143-erd)
    - [14.4 API](#144-api)
    - [14.5 Khác biệt với `main`, ADR lịch sử và sai lệch tài liệu – code](#145-khác-biệt-với-main-adr-lịch-sử-và-sai-lệch-tài-liệu--code)
    - [14.6 Truy vết nguồn](#146-truy-vết-nguồn)
    - [14.7 Phân loại ưu tiên](#147-phân-loại-ưu-tiên)

---

## 1. Bối cảnh và vấn đề

Flash sale là lúc nhiều khách cùng mua một sản phẩm có tồn kho giới hạn. Hệ thống phải ngăn bán vượt tồn, không trừ kho hai lần khi client gửi lại yêu cầu, và vẫn phục hồi được khi phản hồi bị mất sau khi giao dịch đã commit. Repo này là backend mô phỏng tình huống đó. Repo đã tách phần tồn kho thành một dịch vụ riêng để kiểm chứng quyền sở hữu dữ liệu và hành vi khi lời gọi qua mạng gặp lỗi.

**Phía người mua (client gọi API)**

- Gửi yêu cầu mua, mạng chập chờn, client gửi lại. Nếu hệ thống coi đó là lần mua mới thì kho bị trừ hai lần.
- Phản hồi bị mất giữa chừng nên người mua không biết đơn đã được tạo hay chưa, và đã giữ được hàng hay chưa.
- Client dùng lại một mã yêu cầu cũ cho một lần mua có nội dung khác. Hệ thống phải phân biệt được hai trường hợp này.

**Phía hệ thống và vận hành**

- Nhiều yêu cầu cùng tranh đơn vị hàng cuối cùng, có khi đến từ hai bản sao dịch vụ khác nhau. Không có cơ chế đồng thời phù hợp thì tồn kho bị bán vượt.
- Lời gọi giữ hàng hết thời gian chờ sau khi Inventory đã commit. Order không biết hàng đã được giữ hay chưa.
- Inventory ngừng hoạt động, hoặc Order bị dừng khi đang chờ phản hồi. Đơn đã ghi phải được kết thúc đúng sau khi tiến trình khởi động lại.
- Tác vụ hủy và phản hồi giữ hàng đến muộn cùng muốn kết thúc một đơn. Yêu cầu hủy cũng có thể đến trước cả yêu cầu giữ hàng.
- Khi tách khỏi bản monolith, lượng hàng đã bán nằm trong số dư tồn kho cần chuyển sang. Sao lưu và phục hồi phải xét hai cơ sở dữ liệu như một cặp.

Hệ thống giải quyết bằng cách tách **Order Service** (danh mục, đơn hàng, giá mua) khỏi **Inventory Service** (tồn khả dụng, bản ghi giữ hàng), mỗi dịch vụ có cơ sở dữ liệu riêng. Order commit đơn `PENDING` và giá mua trước khi gọi Inventory. Yêu cầu trùng `Idempotency-Key` chỉ đọc lại đơn hiện có. Inventory chống trừ kho lặp theo `orderId`. Đơn chưa rõ kết quả trả `202` và được bộ đối soát xác nhận `CONFIRMED` hoặc quyết định hủy. Khi hủy, Order ghi `cancel_requested` trước khi gọi release. Inventory hoàn kho tối đa một lần hoặc ghi dấu hủy để chặn yêu cầu giữ hàng đến muộn.

## 2. Mục tiêu và ngoài mục tiêu

### Mục tiêu

| Mã | Mục tiêu | Cơ chế hiện thực | Kiểm chứng |
| --- | --- | --- | --- |
| G1 | Không bán vượt tồn ở mọi chế độ khóa an toàn, kể cả khi hai bản sao Inventory cùng ghi một DB. | Trừ kho có điều kiện hoặc kiểm tra phiên bản; `CHECK (stock >= 0)` | `ReservationIntegrationTest` (2 JVM); 72 lượt benchmark |
| G2 | Mỗi `Idempotency-Key` tạo tối đa một đơn và một lần giữ hàng. | Unique index một phần trên `orders.idempotency_key`; `INSERT … ON CONFLICT DO NOTHING` | `OrderServiceIntegrationTest`; `restore.json` (32 POST, một ID) |
| G3 | Mỗi `orderId` trừ kho tối đa một lần và hoàn kho tối đa một lần. | `stock_reservations.order_id UNIQUE`; release khóa bản ghi bằng `FOR UPDATE` | `duplicateReserveAndReleaseAcrossTwoJvmsMutateStockOnce` |
| G4 | Đơn chưa rõ kết quả luôn được đưa về trạng thái cuối khi dịch vụ phục hồi, kể cả sau khi Order khởi động lại. | Trạng thái chờ, cờ hủy và thời điểm thử lại lưu trong `order_db`; bộ đối soát chạy theo lịch | `faults.json`, `faults-repeat.json`, test khởi động lại Order |
| G5 | Mỗi DB có đúng một dịch vụ chịu trách nhiệm ghi. | `order_db` thuộc Order, `inventory_db` thuộc Inventory; Flyway riêng; không có khóa ngoại liên DB | ADR-002; compose |
| G6 | So sánh được các chế độ khóa và hai kiến trúc bằng phép đo tái lập được. | 5 chế độ khóa cấu hình theo triển khai; bộ script benchmark | `docs/benchmarks/README.md`, `purchase-matrix/` |

### Ngoài mục tiêu

- **Xác thực và phân quyền người dùng.** Code không có module bảo mật nào. API mua hàng nhận mọi client có quyền truy cập cổng của Order.
- **Thanh toán.** Một đơn kết thúc ở `CONFIRMED` hoặc `REJECTED`; không có bước thanh toán.
- **Đơn nhiều sản phẩm.** Mỗi yêu cầu mua chỉ chứa một `productId` và một `quantity`, nên mỗi đơn có đúng một dòng hàng.
- **Khách tự hủy đơn.** Chỉ bộ đối soát quyết định hủy, khi đơn chờ quá `orders.cancel-age-ms`.
- **Sửa hoặc xóa sản phẩm qua API.** Danh mục chỉ có tạo mới và đọc.
- **API gateway và message broker.** Order gọi Inventory bằng REST đồng bộ, luân phiên hai địa chỉ.
- **Mô phỏng WAN.** Benchmark chạy trên một máy, qua Docker bridge.
- **Mở rộng đa máy, failover PostgreSQL, thời gian phục hồi khi mất kết nối kéo dài.** Repo ghi rõ các điểm này vẫn cần kiểm chứng.
- **Dọn bản ghi giữ hàng cũ.** Inventory giữ bản ghi giữ hàng và bản ghi hủy vô thời hạn để xử lý yêu cầu gửi lại.

## 3. Người dùng và tác nhân

| Tác nhân | Nhu cầu | Vấn đề gặp phải | Hành vi chính trong hệ thống |
| --- | --- | --- | --- |
| **Người mua** (client HTTP gọi Order) | Mua một số lượng của một sản phẩm và biết chắc kết quả | Gửi lại khi mạng lỗi; mất phản hồi | `POST /api/v1/orders` kèm `Idempotency-Key`; `GET /api/v1/orders/{id}` |
| **Người vận hành** | Tạo sản phẩm có tồn ban đầu; chuẩn bị dữ liệu thử; chạy mô phỏng | Kho chưa khởi tạo xong ở Inventory; mô phỏng chạy sai chế độ khóa | `POST /api/v1/products`, `GET /api/v1/products/{id}`; với profile `lab`: reset kho, `POST /api/v1/simulations` |
| **Kỹ sư kiểm chứng** | Đo hiệu năng và diễn tập sự cố trên dữ liệu thật của hai DB | Kết quả đo khó tái lập; phải tự đối chiếu hai DB | Chạy `load-test/benchmark/*`, `scripts/reliability/*`, `scripts/smoke-orders.py` |
| **Order Service** (tác nhân hệ thống đối với Inventory) | Giữ hàng, tra cứu, hoàn kho, khởi tạo và đọc tồn | Phản hồi mất, 5xx, timeout, dữ liệu trả về sai | `ReservationClient`, `StockClient` gọi `/internal/v1/...` |
| **Tác vụ định kỳ** (`@Scheduled` trong Order) | Kết thúc đơn `PENDING`; hoàn tất lệnh khởi tạo kho còn treo | Gián đoạn kéo dài; tiến trình khởi động lại | `OrderService.reconcile()` mỗi 1000 ms; `ProductService.resumeInitialization()` mỗi 5000 ms |

## 4. User stories theo epic

| Epic | Mã | User story | FR |
| --- | --- | --- | --- |
| E1 Danh mục và khởi tạo tồn kho | US-01 | Là người vận hành, tôi muốn tạo sản phẩm kèm tồn ban đầu và biết kho đã được Inventory xác nhận hay chưa. | FR-01, FR-03 |
| | US-02 | Là người vận hành, tôi muốn xem sản phẩm kèm tồn hiện tại và phiên bản tồn kho. | FR-02 |
| | US-03 | Là Order Service, tôi muốn gửi lại lệnh khởi tạo kho sau khi mất phản hồi mà không làm tăng lại số hàng đã bán. | FR-03, FR-04 |
| | US-04 | Là người mua, tôi không được mua sản phẩm khi kho của nó chưa khởi tạo xong. | FR-05 |
| | US-05 | Là người vận hành, tôi muốn chuyển số dư tồn kho từ bản monolith sang Inventory mà không mất lượng hàng đã bán. | FR-06 |
| E2 Đặt hàng | US-06 | Là người mua, tôi muốn đặt hàng và nhận mã HTTP cho biết đơn đã xác nhận, đang chờ hay bị từ chối. | FR-07, FR-09, FR-10 |
| | US-07 | Là người vận hành, tôi muốn mỗi đơn lưu giá tại thời điểm mua. | FR-08 |
| | US-08 | Là người mua, tôi muốn tra cứu đơn theo mã đơn. | FR-11 |
| E3 Không trừ kho trùng | US-09 | Là người mua, tôi muốn gửi lại cùng `Idempotency-Key` mà không tạo đơn thứ hai, và bị báo lỗi nếu dùng khóa đó cho nội dung khác. | FR-12 |
| | US-10 | Là Order Service, tôi muốn gửi lại yêu cầu giữ hàng với cùng `orderId` mà kho không bị trừ thêm. | FR-13 |
| | US-11 | Là Order Service, tôi muốn retry có giới hạn và không tin phản hồi sai mã đơn, mã sản phẩm hoặc số lượng. | FR-14, FR-15 |
| E4 Đối soát và hoàn kho | US-12 | Là tác vụ định kỳ, tôi muốn kết thúc các đơn `PENDING` khi Inventory trả lời trở lại. | FR-16, FR-20 |
| | US-13 | Là tác vụ định kỳ, tôi muốn hủy đơn chờ quá hạn và hoàn kho đúng một lần. | FR-17, FR-18 |
| | US-14 | Là Inventory Service, tôi muốn chặn yêu cầu giữ hàng đến sau yêu cầu hủy. | FR-19 |
| E5 Chế độ khóa | US-15 | Là kỹ sư kiểm chứng, tôi muốn chọn chế độ khóa theo triển khai để so sánh hành vi đồng thời. | FR-21, FR-22, FR-23, FR-25 |
| | US-16 | Là kỹ sư kiểm chứng, tôi muốn tái hiện lỗi mất cập nhật bằng một chế độ không an toàn, nhưng chế độ này phải tắt mặc định. | FR-24 |
| E6 Kiểm chứng | US-17 | Là kỹ sư kiểm chứng, tôi muốn đo monolith và hai dịch vụ cùng điều kiện, có đối chiếu DB sau mỗi lượt. | NFR-10 |
| | US-18 | Là kỹ sư kiểm chứng, tôi muốn diễn tập dừng tiến trình, mất phản hồi, mất Redis và khôi phục cặp DB. | NFR-05, NFR-07, NFR-08, NFR-16 |
| E7 Vận hành và triển khai | US-19 | Là người vận hành, tôi muốn khởi động toàn bộ hệ thống bằng một lệnh Compose có health check. | NFR-11, NFR-13 |
| | US-20 | Là người vận hành, tôi muốn tra log của một request theo `requestId`. | FR-26 |
| E8 Tính năng phòng thí nghiệm (chỉ bật khi `ORDER_PROFILES` có `lab`) | US-21 | Là người vận hành, tôi muốn đặt lại tồn kho của sản phẩm thử. | FR-27 |
| | US-22 | Là người vận hành, tôi muốn bắn N yêu cầu mua đồng thời và xem kết quả tổng hợp, kể cả dấu hiệu bán vượt. | FR-28, FR-29 |

## 5. Yêu cầu chức năng

Ưu tiên **P0**, **P1**, **P2** là phân loại của tác giả PRD; repo không gán ưu tiên. Tiêu chí ở mục 14.7.

### 5.1 Bảng yêu cầu

| Mã | Tên | Mô tả | Vai trò | Ưu tiên | Hiện thực |
| --- | --- | --- | --- | --- | --- |
| **E1** | | | | | |
| FR-01 | Tạo sản phẩm | Nhận `name` (bắt buộc, ≤255 ký tự), `price` (≥0, tối đa 10 chữ số phần nguyên và 2 chữ số thập phân), `initialStock` (≥0). Lưu sản phẩm cùng `pending_initial_stock`, rồi gọi Inventory khởi tạo kho. Trả `201` kèm `stock` khi Inventory xác nhận; trả `202` với `stock: null` khi chưa xác nhận. | Người vận hành | P1 | `POST /api/v1/products`; `ProductService.createProduct` |
| FR-02 | Xem sản phẩm | Trả sản phẩm kèm `stock` và `inventoryVersion` đọc từ Inventory. Nếu lệnh khởi tạo còn treo thì gửi lại lệnh đó; vẫn chưa xác nhận thì trả `202`. Không có sản phẩm thì `404`. | Người vận hành | P1 | `GET /api/v1/products/{id}`; `GET /internal/v1/inventory/{productId}` |
| FR-03 | Khởi tạo kho một lần | Inventory chèn dòng kho cùng `initial_stock` trong một transaction. Gửi lại đúng số lượng gốc chỉ trả tồn hiện tại, kể cả khi đã bán bớt. Số lượng gốc khác, hoặc dòng kho do API quản trị tạo, trả `409`. Order xóa lệnh khởi tạo chỉ khi giá trị lệnh không đổi. | Order Service | P1 | `POST /internal/v1/inventory/{productId}/initialize`; `ProductRepository.acknowledgeInitialization` |
| FR-04 | Gửi lại lệnh khởi tạo | Tác vụ định kỳ mỗi `inventory.provision-delay-ms` (mặc định 5000 ms) đọc tối đa 16 sản phẩm còn `pending_initial_stock` và gửi lại lệnh. | Tác vụ định kỳ | P1 | `ProductService.resumeInitialization` |
| FR-05 | Chặn mua khi kho chưa khởi tạo | Đơn chỉ được chèn khi `pending_initial_stock IS NULL`. Nếu không, trả `503 Stock initialization pending`. | Hệ thống | P1 | `OrderService.claim` |
| FR-06 | Chuyển tồn từ monolith | Flyway V9 chép `inventory.stock` sang `products.pending_initial_stock`, rồi xóa bảng `inventory` cũ trong cùng giao dịch. Sản phẩm thiếu dòng kho thì migration dừng và hoàn tác. V8 dừng nếu còn đơn `PENDING` cũ, và đổi `SUCCESS`/`FAILED` thành `CONFIRMED`/`REJECTED`. | Người vận hành | P1 | `V8__order_lifecycle.sql`, `V9__transfer_stock_initialization.sql` |
| **E2** | | | | | |
| FR-07 | Đặt hàng | Body `{productId, quantity, lockMode?}`; `productId` bắt buộc, `quantity` từ 1 đến 100, số thực như `1.9` bị từ chối. Header `Idempotency-Key` bắt buộc, dài 1–64 ký tự, không rỗng. Sai thì `400`. Sản phẩm không tồn tại thì `404`. | Người mua | P0 | `POST /api/v1/orders`; `CreateOrderRequest`; `OrderService.purchase` |
| FR-08 | Chụp giá mua | Trong cùng transaction tạo đơn, lưu `order_items.quantity` và `unit_price = products.price`. | Hệ thống | P0 | `OrderService.claim` |
| FR-09 | Giữ hàng tại Inventory | Sau khi transaction Order commit, gọi Inventory với `{orderId, productId, quantity}`. Inventory ghi bản ghi giữ hàng và trừ kho trong một transaction `READ COMMITTED`: thành công là `RESERVED`; thiếu hàng, chưa có dòng kho hoặc lệch phiên bản là `REJECTED`. | Order Service | P0 | `POST /internal/v1/reservations`; `ReservationService.reserve` |
| FR-10 | Mã HTTP theo trạng thái đơn | Đọc lại trạng thái đã lưu rồi trả: `201` đơn mới `CONFIRMED`; `200` gửi lại đơn `CONFIRMED`; `202` `PENDING`; `409` `REJECTED`. | Người mua | P0 | `OrderController.create` |
| FR-11 | Tra cứu đơn | Trả `200` với cả ba trạng thái; `404` nếu không có đơn. | Người mua | P0 | `GET /api/v1/orders/{id}` |
| **E3** | | | | | |
| FR-12 | Idempotency-Key | Đơn được chèn bằng `INSERT … ON CONFLICT (idempotency_key) DO NOTHING`. Yêu cầu trùng khóa không gọi Inventory: payload trùng (`productId`, `quantity`, `lockMode` nếu gửi) thì đọc lại đơn hiện có; payload khác thì `409`. Bên thua khi hai yêu cầu cùng khóa đến đồng thời đọc bản ghi của bên thắng. | Người mua | P0 | `OrderService.claim`, `OrderService.replay` |
| FR-13 | Chống trừ kho lặp theo `orderId` | Mọi thao tác giữ hàng và hoàn kho bắt đầu bằng `INSERT … ON CONFLICT (order_id) DO NOTHING`. Chỉ transaction chèn được bản ghi mới thử trừ kho. Yêu cầu lặp nhận trạng thái đã lưu; khác `productId` hoặc `quantity` thì `409`. | Inventory Service | P0 | `ReservationRepository.insert`, `ReservationService.checkPayload` |
| FR-14 | Retry hữu hạn | Ngoài lần gọi đầu, thử lại tối đa `inventory.retries` lần (mặc định 2, chỉ nhận 0..2), chờ 50 rồi 100 ms, luân phiên địa chỉ Inventory. Chỉ thử lại khi gặp 5xx hoặc lỗi kết nối. GET trả 404 là `MISSING`; 4xx khác là `UNKNOWN`. Timeout kết nối 500 ms, timeout đọc 2000 ms. | Order Service | P0 | `ReservationClient.call`, `InventoryHttp` |
| FR-15 | Chỉ tin phản hồi hợp lệ | Chỉ chấp nhận HTTP 200 có `orderId`, `productId`, `quantity` khớp lệnh và `status` thuộc `RESERVED`/`RELEASED`/`REJECTED`. Các trường hợp khác là `UNKNOWN`, đơn giữ `PENDING`. Không gọi Inventory khi đang trong transaction Order. | Order Service | P0 | `ReservationClient.call`, `InventoryHttp.exchange` |
| **E4** | | | | | |
| FR-16 | Bộ đối soát | Mỗi `orders.reconcile-delay-ms` (1000 ms), chọn tối đa 32 đơn `PENDING` có `next_attempt_at <= now()` và tuổi ≥ `orders.reconcile-age-ms` (5000 ms), xử lý tuần tự. Đơn chưa hủy: tra cứu reservation; nhận `404` thì gửi lại reserve với cùng `orderId`. | Tác vụ định kỳ | P0 | `OrderService.reconcile` |
| FR-17 | Ghi ý định hủy trước khi release | Với đơn có tuổi ≥ `orders.cancel-age-ms` (60000 ms), autocommit `cancel_requested=true` với điều kiện đơn còn `PENDING`, rồi mới gọi release. Cờ hủy và thời điểm thử lại lưu trong DB nên vẫn còn sau khi khởi động lại. | Tác vụ định kỳ | P0 | `OrderService.reconcile(long)` |
| FR-18 | Hoàn kho tối đa một lần | Release khóa bản ghi giữ hàng bằng `SELECT … FOR UPDATE`. Chỉ bản ghi `RESERVED` được cộng lại kho và chuyển `RELEASED`. Bản ghi `RELEASED`/`REJECTED` giữ nguyên. | Inventory Service | P0 | `POST /internal/v1/reservations/{orderId}/release`; `ReservationService.release` |
| FR-19 | Dấu hủy khi release đến trước reserve | Release khi chưa có bản ghi thì chèn bản ghi `RELEASED` mà không đụng tới kho. Reserve đến sau chỉ đọc lại `RELEASED`. | Inventory Service | P0 | `ReservationService.release`, `ReservationService.reserve` |
| FR-20 | Ghi trạng thái cuối có điều kiện | `CONFIRMED` chỉ ghi khi nhận `RESERVED`, đơn còn `PENDING` và `cancel_requested=false`. `REJECTED` (`error_message` = `RESERVATION_REJECTED` hoặc `CANCELLED`) ghi khi nhận `REJECTED`/`RELEASED`, với điều kiện cờ hủy trùng nhánh đang xử lý. Nhánh hủy chỉ kết thúc khi Inventory xác nhận `RELEASED` hoặc `REJECTED`. | Hệ thống | P0 | `OrderService.finish` |
| **E5** | | | | | |
| FR-21 | `ATOMIC` (mặc định) | `UPDATE inventory SET stock = stock - ?, version = version + 1 … WHERE product_id = ? AND stock >= ?`. Chỉ cần PostgreSQL. | Inventory Service | P0 | `InventoryRepository.deductAtomically` |
| FR-22 | `PESSIMISTIC`, `OPTIMISTIC` | `PESSIMISTIC`: `SELECT … FOR UPDATE`, kiểm tra, cập nhật theo phiên bản. `OPTIMISTIC`: đọc không khóa, cập nhật theo phiên bản; xung đột không thử lại và trả `REJECTED` dù còn hàng. | Inventory Service | P1 | `InventoryLockStrategy.deduct` |
| FR-23 | `REDIS` | Khóa Redisson `lock:inventory-service:{productId}`, chờ tối đa `inventory.lock-wait-seconds` (2 s), giữ khóa trong suốt transaction của reserve, release và đặt tồn. Bên trong vẫn cập nhật theo phiên bản. Không lấy được khóa hoặc Redis lỗi trả `503`. Redisson chỉ được tạo ở chế độ này và kết nối lazy. | Inventory Service | P1 | `InventoryLockStrategy.around`, `RedisConfig` |
| FR-24 | `NONE` tắt mặc định | Đọc, chờ 10 ms, ghi đè không điều kiện, để tái hiện mất cập nhật. Inventory từ chối khởi động ở chế độ này nếu `inventory.unsafe-modes-enabled` khác `true`. Compose cố định giá trị `false`. | Kỹ sư kiểm chứng | P2 | `InventoryLockStrategy` constructor; `docker-compose.inventory.yml` |
| FR-25 | Chế độ khóa theo triển khai | Chế độ đặt bằng `INVENTORY_LOCK_MODE`. Order ghi chế độ cấu hình vào `orders.lock_mode`. Nếu client gửi `lockMode` khác chế độ đó thì trả `400`. | Kỹ sư kiểm chứng | P1 | `OrderService.claim`; `docker-compose*.yml` |
| **E7** | | | | | |
| FR-26 | Correlation id | Giữ nguyên `X-Request-Id` hợp lệ (bắt đầu bằng chữ hoặc số, ≤128 ký tự, chỉ gồm chữ, số, `.`, `_`, `:`, `-`); nếu không thì tạo UUID. Phản hồi có `X-Request-Id` và `X-Instance-Id`. `ErrorResponse` có `requestId`. Log có `instanceId` và `requestId`. MDC được dọn sau request và truyền sang worker mô phỏng. Chỉ có ở Order Service. | Người vận hành | P1 | `RequestCorrelationFilter`, `ErrorResponse` |
| **E8 — Tính năng phòng thí nghiệm (chỉ bật khi `ORDER_PROFILES` có `lab`)** | | | | | |
| FR-27 | Đặt lại tồn kho | `{newStock ≥ 0}`. Nếu lệnh khởi tạo còn treo thì khởi tạo trước. Inventory tạo dòng kho nếu chưa có (không ghi `initial_stock`); nếu đã có thì khóa dòng và đặt `stock`. Trả `409` nếu tổng lượng đang giữ hàng cộng `newStock` vượt `Integer.MAX_VALUE`. | Người vận hành | P2 | `POST /api/v1/products/{id}/inventory/reset` (`LabStockController`); `PUT /internal/v1/inventory/{productId}` |
| FR-28 | Chạy simulation | `{productId, initialStock ≥0, concurrentUsers 1..200, lockMode?}`; `lockMode` phải trùng chế độ triển khai, nếu không thì `400`. Đặt lại kho, tạo N luồng cùng chờ một tín hiệu bắt đầu, mỗi luồng mua 1 đơn vị với khóa UUID riêng qua `OrderService`. Lưu kết quả từng luồng (`CONFIRMED`/`REJECTED`/`PENDING`/`ERROR`, lấy tại lúc trả lời) và tổng hợp: `successCount`, `failedCount`, `pendingCount`, `finalStock`, `oversellingDetected` (`finalStock < 0` hoặc `successCount > initialStock`), avg/p95 latency, throughput. Trả `201`. | Người vận hành | P2 | `POST /api/v1/simulations`; `SimulationService.runSimulation` |
| FR-29 | Xem simulation | Trả kết quả tổng hợp và danh sách yêu cầu; `404` nếu không có. | Người vận hành | P2 | `GET /api/v1/simulations/{id}`, `GET /api/v1/simulations/{id}/requests` |

### 5.2 Tiêu chí chấp nhận cho các quy tắc cốt lõi

Loại bằng chứng ghi cuối mỗi tiêu chí. CI chỉ chạy chế độ `ATOMIC`. Test của Order dùng Inventory giả (`InventoryPeer`, tồn ban đầu 3), không dùng Inventory thật.

**AC-01 — Không bán vượt tồn (FR-09, FR-21, FR-22)**
- *Given* sản phẩm 11 có tồn 10, *when* 32 đơn khác nhau, mỗi đơn 3 đơn vị, gửi đồng thời tới hai JVM Inventory, *then* tất cả nhận `200`, số bản ghi `RESERVED` từ 1 đến 3 (đúng 3 ở mọi chế độ trừ `OPTIMISTIC`), tồn bằng `10 − 3 × số RESERVED`, có 32 bản ghi giữ hàng. — *Test tự động – CI* (ATOMIC); chế độ khác: *Test tự động – ngoài CI*.
- *Given* tồn 0, 1 hoặc 10, *when* 20 người mua 1 đơn vị đồng thời qua hai JVM, *then* số `RESERVED` bằng tồn ban đầu (trừ `OPTIMISTIC`, nằm trong khoảng 1..tồn) và tồn cuối bằng tồn ban đầu trừ số thành công. — *Test tự động – CI* (ATOMIC).

**AC-02 — Gửi lại cùng `Idempotency-Key`, cùng payload (FR-12)**
- *Given* đơn với khóa `key`, số lượng 2 đã `CONFIRMED` (`201`), *when* gửi lại `key` với cùng payload, *then* nhận `200`, vẫn một đơn và `unit_price = 12.34`. — *Test tự động – CI* (Inventory giả).
- *Given* sản phẩm còn 3, *when* 16 yêu cầu cùng khóa `racing-key` đến đồng thời, *then* mọi phản hồi thuộc `200`/`201`/`202`, có đúng 1 đơn, 1 dòng hàng, 1 reservation, tồn còn 2. — *Test tự động – CI* (Inventory giả).

**AC-03 — Cùng `Idempotency-Key`, payload khác (FR-12)**
- *Given* đơn `key` đã có số lượng 2, *when* gửi `key` với số lượng 3, *then* nhận `409` và đơn gốc giữ `CONFIRMED`. — *Test tự động – CI* (Inventory giả).
- *Given* hai yêu cầu cùng khóa `contended` với số lượng 1 và 2 đến đồng thời, *then* một yêu cầu nhận `201`, yêu cầu kia nhận `409`, Inventory chỉ nhận 1 lệnh giữ hàng và tồn giảm đúng số lượng của bên thắng. — *Test tự động – CI* (Inventory giả).

**AC-04 — Hết hàng (FR-09, FR-10)**
- *Given* tồn còn 1, *when* đặt 3 đơn vị với khóa mới, *then* nhận `409`, đơn `REJECTED`, tồn vẫn 1. — *Test tự động – CI* (Inventory giả).
- *Given* Inventory thật có tồn 5, *when* giữ 6 đơn vị cho đơn 5, *then* bản ghi là `REJECTED`. Sau khi đặt tồn thành 7 và gửi lại đơn 5, kết quả vẫn `REJECTED` và tồn vẫn 7. — *Test tự động – CI*.

**AC-05 — Timeout sau commit → `202` → đối soát → `CONFIRMED` (FR-14, FR-16, FR-20)**
- *Given* Inventory đã ghi `RESERVED` nhưng giữ phản hồi quá read timeout, *when* client đặt 2 đơn vị, *then* nhận `202`, đơn `PENDING`, tồn giảm một lần (còn 1). *When* bộ đối soát chạy, *then* đơn `CONFIRMED` và tồn vẫn 1. — *Test tự động – CI* (Inventory giả).
- *Given* phản hồi giữ hàng bị bỏ, *when* Order khởi động lại, *then* đơn chuyển `CONFIRMED` trong vòng 10 giây, chỉ có 1 reservation. — *Test tự động – CI* (Inventory giả).
- *Given* Inventory thật bị SIGKILL ngay sau commit giữ hàng, *then* trước khi kill DB ghi `PENDING, false, RESERVED`; sau phục hồi đơn là `CONFIRMED`. — *Script + kết quả đã lưu* (`load-test/results/reliability/faults.json`).

**AC-06 — Hủy → `cancel_requested` → release → `REJECTED` (FR-17, FR-18, FR-20)**
- *Given* đơn `PENDING` chưa có reservation và đã quá hạn hủy, *when* Inventory vẫn trả `503`, *then* đơn giữ `PENDING`. *When* release thành công nhưng phản hồi bị mất, *then* đơn vẫn `PENDING`. *When* lượt đối soát kế tiếp nhận `RELEASED`, *then* đơn `REJECTED`, reservation `RELEASED`, tồn còn 3. — *Test tự động – CI* (Inventory giả).
- *Given* Inventory thật bị kill trước khi gửi phản hồi release, *then* trước phục hồi DB ghi `PENDING, true, RELEASED`; sau phục hồi là `REJECTED, true, RELEASED`. — *Script + kết quả đã lưu* (`faults.json`, mục `lost_release`).

**AC-07 — Release đến trước reserve (FR-19, FR-20)**
- *Given* đơn 3 chưa có bản ghi (GET trả `404`), *when* release đến trước, *then* trả `RELEASED`. Sau khi đặt tồn 5, reserve đơn 3 vẫn trả `RELEASED` và tồn vẫn 5. — *Test tự động – CI*.
- *Given* Inventory đã ghi `RESERVED` nhưng phản hồi bị giữ, *when* bộ đối soát ghi cờ hủy và release, *then* đơn `REJECTED`; khi phản hồi `RESERVED` cũ về, client nhận `409`, tồn trở lại 3, reservation `RELEASED`, không có transaction Order nào treo ở trạng thái `idle in transaction`. — *Test tự động – CI* (Inventory giả).
- *Given* 10 cặp reserve/release cho cùng đơn chạy đua qua hai JVM, *then* release luôn trả `RELEASED`, tồn cuối bằng tồn ban đầu 10. — *Test tự động – CI*.

**AC-08 — Hoàn kho tối đa một lần (FR-13, FR-18)**
- *Given* tồn 10, *when* 24 reserve giống nhau (3 đơn vị) rồi 24 release giống nhau gửi đồng thời qua hai JVM, *then* mọi reserve trả `RESERVED`, tồn 7 và `version = 1`; mọi release trả `RELEASED`, tồn 10, `version = 2`, có 1 bản ghi `RELEASED`; reserve lần nữa trả `RELEASED`. — *Test tự động – CI*.

**AC-09 — Lỗi khi commit không để lại thay đổi một nửa (FR-09, FR-18)**
- *Given* trigger PostgreSQL gây lỗi lúc commit, *when* reserve, *then* trả `500`, tồn và bản ghi giữ hàng không đổi. *When* release một bản ghi `RESERVED`, *then* trả `500`, tồn và trạng thái `RESERVED` giữ nguyên. — *Test tự động – CI*.

**AC-10 — Mất Redis (FR-21, FR-23)**
- *Given* container Redis bị pause, *when* reserve 3 đơn vị từ tồn 10, *then* ở `ATOMIC` trả `RESERVED`, tồn 7; ở `REDIS` trả `503`, tồn 10, không có bản ghi; sau khi Redis chạy lại và khóa cũ hết hạn, gửi lại thì `RESERVED`. — `ATOMIC`: *Test tự động – CI*; `REDIS`: *Test tự động – ngoài CI*; qua Order: *Script + kết quả đã lưu* (`redis-recovery.json`).

## 6. Luồng nghiệp vụ và sơ đồ

### 6.1 Use case tổng thể

Sơ đồ cho thấy ai dùng chức năng nào của hai dịch vụ. Các tính năng phòng thí nghiệm nằm trong một package riêng, chỉ có khi bật profile `lab`. "Chạy simulation" luôn gọi "Reset kho" và "Đặt hàng" (`<<include>>`). Inventory chỉ được Order Service gọi.

![Sơ đồ use case tổng thể](diagrams/img/use-case.png)

### 6.2 Luồng đặt hàng

Đơn và giá mua được commit ở `order_db` trước khi Order gọi Inventory. Yêu cầu gửi lại không gọi Inventory. Kết quả cuối được ghi bằng câu lệnh UPDATE có điều kiện, rồi Order đọc lại trạng thái đã lưu để chọn mã HTTP.

![Luồng đặt hàng](diagrams/img/activity-purchase.png)

### 6.3 Trừ kho theo chế độ khóa

Mọi chế độ đều dùng `INSERT … ON CONFLICT (order_id)` để chỉ trừ kho một lần cho mỗi đơn. Các chế độ chỉ khác nhau ở bước `deduct()`. Riêng `REDIS` giữ khóa Redisson quanh toàn bộ transaction.

![Trừ kho theo chế độ khóa](diagrams/img/activity-lock-modes.png)

### 6.4 Đặt hàng một lần duy nhất với Idempotency-Key

Hai transaction cục bộ ở hai DB, nối với nhau bằng REST. Gửi lại cùng khóa chỉ đọc đơn đã lưu. Payload khác bị từ chối bằng `409`.

![Đặt hàng một lần duy nhất](diagrams/img/sequence-idempotency.png)

### 6.5 Hết hàng

Ở `ATOMIC`, câu UPDATE có điều kiện không cập nhật dòng nào, nên bản ghi chuyển `REJECTED` trong cùng transaction. Gửi lại cùng `orderId` sau đó vẫn nhận `REJECTED`, kể cả khi kho đã được nạp thêm.

![Hết hàng](diagrams/img/sequence-out-of-stock.png)

### 6.6 Chưa rõ kết quả và đối soát

Sơ đồ hoạt động cho thấy cách bộ đối soát chọn đơn và quyết định nhánh tra cứu hay nhánh hủy. Sơ đồ tuần tự minh họa trường hợp Inventory đã commit nhưng mọi lần gọi đều mất phản hồi.

![Bộ đối soát](diagrams/img/activity-reconcile.png)

![Timeout sau commit và đối soát](diagrams/img/sequence-timeout-reconcile.png)

### 6.7 Hủy và hoàn kho, kể cả release đến trước reserve

Ý định hủy được commit trước mọi lời gọi mạng. Inventory hoàn kho một lần, hoặc ghi dấu hủy nếu chưa có bản ghi. Phản hồi `RESERVED` đến muộn không xác nhận được đơn vì điều kiện `cancel_requested=false` không còn đúng.

![Hủy và hoàn kho](diagrams/img/sequence-cancel-release.png)

### 6.8 Chế độ REDIS: thứ tự khóa và transaction

Khóa Redis được lấy trước khi mở transaction và chỉ trả sau khi transaction commit hoặc rollback. Không lấy được khóa thì Inventory trả `503`, phía Order xem như `UNKNOWN`.

![Chế độ REDIS](diagrams/img/sequence-redis.png)

### 6.9 Vòng đời đơn hàng

`PENDING` có hai trạng thái con theo cờ `cancel_requested`. `CONFIRMED` và `REJECTED` là trạng thái cuối. Mọi chuyển trạng thái cuối đều kiểm tra đơn còn `PENDING` và giá trị cờ hủy.

![Vòng đời đơn hàng](diagrams/img/state-order.png)

### 6.10 Vòng đời giữ hàng (reservation)

Bản ghi giữ hàng chỉ đi một bước, từ "chưa có" sang một trong ba trạng thái. Trường hợp duy nhất có bước thứ hai là `RESERVED` → `RELEASED`.

![Vòng đời giữ hàng](diagrams/img/state-reservation.png)

### 6.11 Mô phỏng (simulation)

Simulation gọi `OrderService` ngay trong tiến trình Order, không qua HTTP. Mã `httpStatus` lưu cho từng yêu cầu được suy ra từ trạng thái đơn. Kết quả ghi theo trạng thái tại lúc trả lời; đơn còn chờ được đếm vào `pendingCount`.

![Mô phỏng](diagrams/img/sequence-simulation.png)

## 7. Yêu cầu phi chức năng

| Mã | Nhóm | Yêu cầu | Tiêu chí | Kết quả đã kiểm chứng |
| --- | --- | --- | --- | --- |
| NFR-01 | Toàn vẹn và đồng thời | Tồn kho không bao giờ âm. | `CHECK (stock >= 0)` ở `inventory_db`; UPDATE âm bị từ chối với SQLSTATE `23514` | `negativeStockIsRejectedByPostgres` đạt; 72 lượt benchmark: bán vượt 0 |
| NFR-02 | Toàn vẹn và đồng thời | Mỗi đơn có tối đa một bản ghi giữ hàng. | `stock_reservations.order_id UNIQUE`; reserve hoặc release lặp không tăng `version` | AC-08 đạt |
| NFR-03 | Toàn vẹn và đồng thời | Biến động kho và trạng thái giữ hàng cùng commit hoặc cùng rollback. | Một transaction `READ COMMITTED` cho mỗi thao tác | AC-09 đạt |
| NFR-04 | Idempotency | Một khóa, một đơn. | Unique index một phần `idx_orders_idempotency_key`; khóa dài 1–64 ký tự | AC-02, AC-03 đạt; 32 POST thật cùng khóa trả một ID (`restore.json`) |
| NFR-05 | Khả năng phục hồi | Đơn chờ không mất khi tiến trình dừng. | Đơn `PENDING`, cờ hủy, `next_attempt_at` lưu trong `order_db` trước mọi lời gọi mạng | SIGKILL Inventory và Order: đơn về `CONFIRMED` (`faults.json`) |
| NFR-06 | Khả năng phục hồi | Mỗi lời gọi mạng có thời hạn. | Connect 500 ms, read 2000 ms, tối đa 2 lần thử lại (50 và 100 ms); REDIS chờ khóa 2 s | Cấu hình mặc định trong code; AC-05 |
| NFR-07 | Khả năng phục hồi | Tuổi đơn chờ nằm trong ngưỡng repo đặt cho máy thử nghiệm. | Mục tiêu: `PENDING` tối đa **90 giây** tính từ `requested_at`, với backlog 96 đơn và một gián đoạn ngắn | 96/96 `CONFIRMED`, tuổi lớn nhất 20,89 s; lượt lặp lại 27,87 s (mục 8.1) |
| NFR-08 | Khả năng phục hồi | `ATOMIC` không phụ thuộc Redis. | Inventory không chờ Redis khi khởi động; Redisson chỉ tạo ở chế độ `REDIS` | Cold start khi Redis unhealthy: giữ hàng `ATOMIC` thành công, tồn từ 1 xuống 0 (`cold-start-after.json`) |
| NFR-09 | Hiệu năng | Đo thông lượng và độ trễ của cả hai kiến trúc. | Repo không đặt ngưỡng hiệu năng. Đo HTTP/s, chấp nhận/s, xác nhận/s, p50/p95/p99 theo phương pháp ở mục 8.2 | Bảng mục 8.2 |
| NFR-10 | Khả năng tái lập phép đo | Phép đo lặp lại được và kiểm chứng được. | Tạo lại container trước mỗi chế độ, reset DB, bộ sinh ID và Redis trước từng lượt; lưu mẫu k6, snapshot SQL, thông số máy, SHA-256 | `purchase-matrix/` có đủ 72 lượt; `environment.json`, `application.sha256` |
| NFR-11 | Vận hành | Schema có phiên bản, mỗi dịch vụ quản lý riêng. | Flyway riêng (Order V1–V9, Inventory V1–V3); Order dùng `ddl-auto: validate`; migration dừng khi dữ liệu không hợp lệ | `AtomicMigrationIntegrationTest` đạt |
| NFR-12 | Vận hành | Kiểm thử trước khi tích hợp. | CI chạy `./mvnw clean test` và đóng gói jar ở mỗi push và pull request | `reactor.txt`: BUILD SUCCESS. CI chỉ chạy `ATOMIC` |
| NFR-13 | Vận hành | Triển khai lặp lại được, ít cổng mở. | Image nhiều tầng, user không phải root; health check `/actuator/health`; chỉ Order mở cổng trên `127.0.0.1`; PostgreSQL và Redis nằm trong mạng `internal` | `docker-compose.yml`, `Dockerfile` |
| NFR-14 | Quan sát | Truy vết một request qua log. | FR-26; chỉ Order có filter, Inventory không đọc `X-Request-Id` | `RequestCorrelationIntegrationTest` đạt |
| NFR-15 | Toàn vẹn dữ liệu đầu vào | Không ép số thực thành số nguyên. | `accept-float-as-int: false` ở cả hai dịch vụ; body không đọc được trả `400` | `fractionalIdentifiersAndQuantitiesCannotCreateAnOrder` đạt; lỗi cũ trả 201 được lưu ở `fractional-before.txt` |
| NFR-16 | Khả năng phục hồi | Sao lưu và khôi phục hai DB như một cặp. | Chặn mọi writer, `pg_dump -Fc` cả hai DB, manifest và checksum, restore vào DB trống, đối chiếu trước khi mở lại | Hai lượt restore kết thúc với tồn 11, không còn `PENDING` (`restore.json`, `restore-tag.json`) |

## 8. Kết quả kiểm chứng

Mục tiêu định lượng duy nhất repo đặt ra là tuổi đơn `PENDING` tối đa 90 giây trên máy thử nghiệm (NFR-07). Mọi con số còn lại là **số liệu đã đo**, không phải mục tiêu.

### 8.1 Tính đúng đắn

| Phép đo | Điều kiện | Kết quả | Nguồn |
| --- | --- | --- | --- |
| Benchmark mua hàng | 72 lượt đo, 4 chế độ × 3 mức VU × 2 kiến trúc × 3 lượt | **237.961 request HTTP**; số lượng bán vượt tồn 0; `tồn đầu − lượng đã mua − tồn cuối` = 0 cho từng SKU; không còn `PENDING`; 0 phản hồi `202` | `README.md`, `docs/benchmarks/README.md`, `purchase-matrix/results.json` |
| Đối chiếu hai DB (rest) | 60.043 lần mua qua hai dịch vụ | 59.735 `CONFIRMED` khớp `RESERVED`; 308 `REJECTED` khớp reservation bị từ chối | `docs/benchmarks/README.md` |
| SIGKILL Inventory khi trả reserve | Order read timeout 30 s, 1 lần thử lại | Trước kill: `PENDING, false, RESERVED`; sau: `CONFIRMED` | `faults.json` (`inventory_kill`) |
| SIGKILL Order khi đang chờ | Như trên | Trước kill: `PENDING, false, RESERVED`; sau khởi động lại: `CONFIRMED` | `faults.json` (`order_kill`) |
| Phản hồi reserve cũ và release bị mất | Tuổi bắt đầu đối soát 3,5 s, hạn hủy 3 s | Client nhận `202`; trạng thái cuối `REJECTED, true, RELEASED` | `faults.json` (`lost_release`) |
| Backlog và khởi động lại | 96 đơn gửi khi cả hai Inventory dừng, sau đó kill Order; tuổi đối soát 1 s, hạn hủy 60 s, lô 32 | 96/96 `CONFIRMED` ở lượt đầu, tuổi lớn nhất 20,89 giây (file: `20.886232`). Tổng cuối: 98 `CONFIRMED`, 1 `REJECTED`; tồn 150 → 52; `version` 100 | `faults.json`, `KIEM_THU_DO_TIN_CAY.md` |
| Backlog qua nhiều chu kỳ đối soát | Giữ 96 đơn khi Inventory dừng | Số đơn chờ 96 → 84 → 64 → 52 → 32 → 16 → 0; tuổi khi hoàn tất p95 26.15 s, lớn nhất 27.87 s (file: `27.865693`) | `faults-repeat.json` |
| Khôi phục cặp DB từ tag | Đơn lịch sử tạo bằng image từ `monolith-v1` | Hai dump khớp SHA-256; đơn chờ hoàn tất ở tuổi 24.58 giây (file: `24.580551`); tồn 11, không còn `PENDING` | `restore-tag.json` |
| Mất Redis khi mua qua Order | Tạm dừng Redis | `ATOMIC` trả `201`; `REDIS` trả `202`, tồn giữ 5, chưa có bản ghi. Sau phục hồi, gửi lại cùng khóa trả `200`, tồn 3, `version` 1 | `redis-recovery.json` |
| Bộ test | Toàn bộ reactor, `ATOMIC` | Order: 21 ca chạy, 1 bỏ qua (`@Disabled`). Inventory: 16 ca chạy, 2 bỏ qua (chỉ chạy với `REDIS`/`NONE`). BUILD SUCCESS | `reactor.txt` |
| Bộ test theo chế độ | Inventory | `PESSIMISTIC` 14 đạt, `OPTIMISTIC` 14 đạt, `REDIS` 16 đạt; `NONE` tái hiện bán vượt tồn dù tồn cuối bằng 0 | `suite-*.txt` |

### 8.2 Hiệu năng

**Điều kiện đo** (`docs/benchmarks/README.md`):
- Monolith tại tag `monolith-v1` (`3ae96ef`): hai JVM, mỗi JVM 1,5 CPU / 768 MiB; PostgreSQL 2 CPU / 1.024 MiB.
- Order + hai Inventory: mỗi JVM 1 CPU / 512 MiB; mỗi DB 1 CPU / 512 MiB.
- Mỗi kiến trúc có một Redis 0,5 CPU / 128 MiB. k6 chạy trên cùng host.
- 32 SKU, mỗi SKU 100.000 đơn vị. Mỗi request có khóa riêng, mua 1 đơn vị.
- Ba lượt 10 giây cho mỗi mức 20/100/200 VU, constant-vus vòng kín. Làm nóng 15 giây ở 100 VU.
- Bảng dùng trung vị của ba lượt. Số liệu được `report.py` làm tròn tới 1 chữ số thập phân.

| Chế độ | VU | Kiến trúc | HTTP/s | Chấp nhận/s | Xác nhận/s (min–max) | HTTP p50/p95/p99 (ms) | HTTP ngoài 2xx | Tổng xác nhận / yêu cầu |
|---|---:|---|---:|---:|---:|---:|---:|---:|
| ATOMIC | 20 | mono | 359.7 | 359.7 | 359.7 (239.9–405.0) | 31/166/181 | 0.00% | 10095 / 10095 |
| ATOMIC | 20 | rest | 116.0 | 116.0 | 116.0 (86.2–139.6) | 194/290/299 | 0.00% | 3443 / 3443 |
| ATOMIC | 100 | mono | 484.5 | 484.5 | 484.5 (435.3–544.7) | 86/701/984 | 0.00% | 14939 / 14939 |
| ATOMIC | 100 | rest | 170.7 | 170.7 | 170.7 (161.4–187.3) | 508/1189/1495 | 0.00% | 5374 / 5374 |
| ATOMIC | 200 | mono | 663.9 | 663.9 | 663.9 (589.4–759.6) | 34/1097/1503 | 0.00% | 20771 / 20771 |
| ATOMIC | 200 | rest | 212.2 | 212.2 | 212.2 (195.3–231.0) | 897/1896/2605 | 0.00% | 6706 / 6706 |
| PESSIMISTIC | 20 | mono | 442.6 | 442.6 | 442.6 (355.3–497.9) | 17/103/177 | 0.00% | 13015 / 13015 |
| PESSIMISTIC | 20 | rest | 126.2 | 126.2 | 126.2 (91.8–149.3) | 189/207/295 | 0.00% | 3705 / 3705 |
| PESSIMISTIC | 100 | mono | 617.2 | 617.2 | 617.2 (533.9–623.2) | 17/586/788 | 0.00% | 18036 / 18036 |
| PESSIMISTIC | 100 | rest | 173.8 | 173.8 | 173.8 (171.5–183.2) | 505/1105/1400 | 0.00% | 5432 / 5432 |
| PESSIMISTIC | 200 | mono | 775.5 | 775.5 | 775.5 (708.6–896.6) | 19/982/1320 | 0.00% | 24347 / 24347 |
| PESSIMISTIC | 200 | rest | 205.4 | 205.4 | 205.4 (179.6–233.6) | 894/2092/2702 | 0.00% | 6504 / 6504 |
| OPTIMISTIC | 20 | mono | 359.8 | 355.8 | 355.8 (234.5–401.5) | 23/170/184 | 1.38% | 9975 / 10115 |
| OPTIMISTIC | 20 | rest | 119.3 | 119.3 | 119.3 (90.2–147.4) | 192/289/302 | 0.00% | 3598 / 3598 |
| OPTIMISTIC | 100 | mono | 478.2 | 422.7 | 422.7 (375.9–456.2) | 64/705/988 | 11.49% | 12914 / 14591 |
| OPTIMISTIC | 100 | rest | 174.8 | 171.1 | 171.1 (161.0–177.3) | 508/1112/1400 | 2.00% | 5255 / 5362 |
| OPTIMISTIC | 200 | mono | 625.4 | 547.1 | 547.1 (498.5–625.4) | 72/1185/1592 | 12.31% | 17268 / 19691 |
| OPTIMISTIC | 200 | rest | 212.4 | 206.3 | 206.3 (190.7–221.2) | 821/1943/2596 | 3.00% | 6505 / 6706 |
| REDIS | 20 | mono | 306.5 | 306.5 | 306.5 (215.4–342.5) | 57/165/187 | 0.00% | 8702 / 8702 |
| REDIS | 20 | rest | 96.7 | 96.7 | 96.7 (80.0–126.1) | 201/299/384 | 0.00% | 3068 / 3068 |
| REDIS | 100 | mono | 338.6 | 337.8 | 337.8 (326.1–349.3) | 111/977/1511 | 0.18% | 10461 / 10480 |
| REDIS | 100 | rest | 151.0 | 151.0 | 151.0 (138.6–151.6) | 604/1294/1614 | 0.00% | 4589 / 4589 |
| REDIS | 200 | mono | 404.6 | 397.9 | 397.9 (382.5–444.4) | 153/1603/2102 | 1.74% | 12908 / 13136 |
| REDIS | 200 | rest | 183.5 | 183.5 | 183.5 (152.3–187.4) | 1005/2195/2893 | 0.00% | 5556 / 5556 |

| Kiến trúc | Mã HTTP, tổng 36 lượt | Trạng thái đã lưu | Số HTTP 202 | Từ 202 tới kết thúc p50/p95/max (ms) |
|---|---|---|---:|---|
| mono | 201=173431, 409=4487 | SUCCESS=173431 | 0 | không có mẫu |
| rest | 201=59735, 409=308 | CONFIRMED=59735, REJECTED=308 | 0 | không có mẫu |

### 8.3 Diễn giải

**Số liệu cho thấy:**
- **Monolith có trung vị số đơn xác nhận/giây cao hơn kiến trúc hai dịch vụ ở cả 12 tổ hợp** chế độ khóa × mức tải. Ví dụ với `ATOMIC` ở 200 VU: 663.9 so với 212.2.
- Hai dịch vụ tốn thêm một yêu cầu HTTP nội bộ và các lần commit riêng, đồng thời chia ngân sách CPU cho nhiều tiến trình hơn.
- **`OPTIMISTIC` từ chối yêu cầu dù vẫn còn hàng.** Yêu cầu tranh cùng phiên bản bị từ chối mà không thử lại: tỷ lệ ngoài 2xx của mono là 1.38%, 11.49%, 12.31%; của rest là 0.00%, 2.00%, 3.00%. Các phản hồi `409` của `REDIS` phía monolith cũng được tính là thất bại.
- Không có phản hồi `202` trong 72 lượt chuẩn, nên thông lượng chấp nhận và thông lượng xác nhận trùng nhau. Các ca gây lỗi riêng cho thấy hai thông lượng này có thể khác nhau khi Inventory ngừng hoạt động.

**Số liệu không chứng minh được:**
- Đây là phép đo hệ thống toàn phần. Nó không tách riêng chi phí của từng yếu tố (chặng HTTP, commit riêng, chia CPU).
- Phép đo ngắn, chạy trên một máy, VU tăng dần, JIT và cache có thể còn thay đổi. Kết quả không dự báo công suất ổn định dài hạn, độ trễ mạng liên vùng, hay thông lượng khi lưu lượng đến với tốc độ cố định.
- Benchmark chưa kiểm chứng mở rộng đa máy, chuyển đổi dự phòng PostgreSQL, hay thời gian phục hồi khi mất kết nối kéo dài.
- Theo `KIEM_THU_DO_TIN_CAY.md`, khi mất liên lạc lâu, số đơn chờ có thể vượt ngưỡng 90 giây.

### 8.4 Lý do chọn ATOMIC làm mặc định

ADR-001 bổ sung `ATOMIC` như một chiến lược thêm vào và giữ nguyên các chế độ cũ. ADR nêu các đặc tính của `ATOMIC`:
- Bước kiểm tra tồn và bước trừ kho nằm trong cùng một câu lệnh ghi.
- Luồng mua không cần thao tác Redis nào.
- Lệnh cập nhật không có dòng nào được ghi nghĩa là thiếu hàng.

ADR-001 cũng lưu ý rằng `ATOMIC` không phải lock-free (PostgreSQL vẫn giữ khóa dòng tới khi transaction kết thúc) và không có vòng retry riêng. ADR nói rõ không xếp hạng tốc độ giữa các chế độ: các chế độ được giữ lại để so sánh, *"not because one is universally fastest"*.

Lý do cụ thể để chọn `ATOMIC` làm **mặc định**: Repo không đề cập.

## 9. Phạm vi và các giai đoạn

| Giai đoạn | Mốc Git | Nội dung |
| --- | --- | --- |
| Monolith 4 chế độ khóa | `main` (`02f2d99`) | Một ứng dụng Spring Boot với `NONE`, `OPTIMISTIC`, `PESSIMISTIC`, `REDIS`; migration V1–V6. |
| Thêm ATOMIC | `be12ae7`, `a2c4d6d` | Chiến lược `ATOMIC` và migration V7 (ADR-001). Bằng chứng [`atomic-lock-comparison`](load-test/results/atomic-lock-comparison/): mỗi chế độ chỉ có 5 đơn vị hàng, nên phần lớn phản hồi là hết hàng; theo ADR-001, phép đo này không xác lập năng lực xử lý đơn thành công. |
| Monolith hai instance | `8296f5b` … `3ae96ef` = tag `monolith-v1` | Hai JVM dùng chung PostgreSQL và Redis, có correlation id. Bằng chứng [`multi-instance-proof`](load-test/results/multi-instance-proof/): k6 luân phiên hai URL và đối chiếu số đơn, tổng số lượng, khóa idempotency, tồn kho trong DB sau mỗi lượt (4 chế độ an toàn; `NONE` chạy riêng để tái hiện bán vượt). Repo ghi đây là phép thử ngắn để kiểm tính đúng, không phải ước tính công suất. |
| Tách Inventory Service | `6683386` | Dịch vụ tồn kho độc lập với `inventory_db` và API `/internal/v1` (ADR-002). |
| Tích hợp giữ hàng và đối soát | `971a594` | Order gọi Inventory qua REST; vòng đời `PENDING`/`CONFIRMED`/`REJECTED`; migration V8, V9 (ADR-003). |
| Kiểm chứng độ tin cậy và benchmark | `7e31a58` | Diễn tập sự cố, khôi phục cặp DB, chiến dịch `purchase-matrix` (mục 8). |
| Cấu hình môi trường | `3143893` | Cấu hình chạy cục bộ và cập nhật tài liệu. |

**Hướng mở rộng:** Repo không đề cập.

## 10. Giả định, ràng buộc, phụ thuộc

**Giả định**
- Mọi bên vận hành dùng Order làm chủ thể duy nhất quyết định hủy đơn, kể cả khi xử lý sự cố.
- Các bản Inventory đang chạy dùng cùng một giá trị `INVENTORY_LOCK_MODE`. Compose truyền cùng biến này cho cả Order.
- Thao tác đặt lại tồn kho chỉ chạy trên sản phẩm thử, khi các đơn trước đó đã xử lý xong.

**Ràng buộc**
- Java 21, Spring Boot 3.5.13, Maven; Testcontainers 1.20.4 cần Docker để chạy test.
- Docker với BuildKit, Docker Compose từ 2.20.3 (dùng `include`); Python 3 cho script.
- PostgreSQL 17.9 trong Compose. Một số test của Order chạy trên `postgres:16`.
- Hai bản Inventory dùng chung một `inventory_db`. Order mở cổng trên loopback; Inventory, PostgreSQL và Redis chỉ nằm trong mạng Docker.
- Redis chỉ cần cho chế độ `REDIS`. `NONE` bị tắt mặc định và Compose cố định `INVENTORY_UNSAFE_MODES_ENABLED: "false"`.
- `inventory.retries` chỉ nhận 0..2. Bộ đối soát xử lý tuần tự 32 đơn mỗi lượt.
- Compose gốc không đặt giới hạn CPU/RAM. Giới hạn tài nguyên chỉ có trong compose của benchmark.
- Sao lưu và phục hồi phải xét `order_db` và `inventory_db` như một cặp, chụp khi đã chặn mọi writer.

**Phụ thuộc**
- PostgreSQL (hai cơ sở dữ liệu), Flyway.
- Redis 7 và Redisson (chỉ ở chế độ `REDIS`).
- k6 và Python 3 cho benchmark và diễn tập; PowerShell cho bộ đo thời monolith.

## 11. Rủi ro và giảm thiểu

| Rủi ro | Tác động | Giảm thiểu hiện có | Nguồn |
| --- | --- | --- | --- |
| Mất liên lạc với Inventory kéo dài | Số đơn chờ tăng và có thể vượt ngưỡng 90 giây; lô 32 đơn chạy tuần tự không đặt giới hạn trên cho tuổi đơn | Đơn giữ `PENDING` cho tới khi có bằng chứng; repo khuyến nghị theo dõi tuổi đơn cũ nhất và tốc độ giảm backlog | `KIEM_THU_DO_TIN_CAY.md`, ADR-003 |
| Khôi phục snapshot cũ của riêng một DB | Mất quan hệ giữa đơn hàng và bản ghi giữ hàng | Quy trình sao lưu theo cặp, manifest, checksum, đối chiếu bằng `verify_databases.py` | ADR-002, `CHUYEN_DU_LIEU_TON_KHO.md` |
| Có writer hoạt động khi chuyển dữ liệu từ monolith | Số dư chuyển sang sai, vì lượng hàng đã bán nằm trong số dư | Dừng mọi writer trước `pg_dump`; V9 dừng khi thiếu dòng kho; so `stock-before`/`stock-after` | ADR-002, `CHUYEN_DU_LIEU_TON_KHO.md` |
| Hủy đơn ngoài Order khi xử lý sự cố | Phá quy tắc phân xử giữa xác nhận và hủy | Quy tắc vận hành: Order là chủ thể quyết định hủy | `VONG_DOI_DON_HANG.md` |
| Redis xử lý lệnh lấy khóa sau khi bên gọi đã hết thời gian chờ | Sản phẩm bị khóa tạm thời đến khi khóa hết hạn | Inventory trả `503`; Order thử lại có giới hạn rồi để bộ đối soát xử lý | `INVENTORY_SERVICE.md`; `redisOutageCannotLeavePartiallyCommittedReservations` |
| `OPTIMISTIC` không thử lại khi xung đột | Từ chối yêu cầu dù còn hàng | Không có; đây là hành vi được ghi nhận của chế độ | ADR-001, benchmark |
| Trộn `NONE` vào khối lượng tải thật | Mất bảo đảm nhất quán, bán vượt tồn | Inventory từ chối khởi động nếu chưa bật cờ unsafe; Compose cố định cờ `false` | ADR-001, `InventoryLockStrategy` |
| Bản ghi giữ hàng và dấu hủy giữ vô thời hạn | Bảng `stock_reservations` tăng liên tục | Không có | `INVENTORY_SERVICE.md` |
| Reset kho chạy song song với luồng mua | Tồn khả dụng thay đổi độc lập với giao dịch mua | Chỉ có ở profile `lab`; khóa dòng và giữ chỗ cho các lần hoàn kho còn treo | `INVENTORY_SERVICE.md`, `CHUYEN_DU_LIEU_TON_KHO.md` |
| Nhãn `orders.lock_mode` lệch với chế độ thật của Inventory (*phát hiện khi đọc code, repo không tự nêu*) | Order ghi và kiểm tra `lockMode` theo cấu hình `inventory.lock-mode` của chính nó, không hỏi Inventory. Chạy ngoài Compose với hai giá trị khác nhau thì nhãn trên đơn và trên simulation sai | Compose truyền cùng biến `INVENTORY_LOCK_MODE` cho Order và Inventory | `OrderService.java:33,53-54`; `SimulationService.java:55-56,63-67`; `docker-compose.yml:35`; `docker-compose.inventory.yml:12` |
| Chuyển đổi dự phòng PostgreSQL, hỏng đĩa, lệch đồng hồ, PITR khi writer còn chạy | Chưa biết hành vi | Không có; repo ghi là chưa thử | `KIEM_THU_DO_TIN_CAY.md`, README |

## 12. Câu hỏi mở

1. Ngưỡng tuổi đơn chờ nào là chấp nhận được khi vận hành thật? Repo yêu cầu chọn ngưỡng này, cố định cấu hình máy và chuẩn bị quy trình phục hồi đồng bộ hai DB trước khi đo tải hoặc thử sự cố mất máy.
2. Thời gian phục hồi khi mất kết nối kéo dài, hành vi khi failover PostgreSQL và khả năng mở rộng đa máy là bao nhiêu? Repo ghi các điểm này vẫn cần kiểm chứng.
3. Có cần dọn bản ghi giữ hàng và bản ghi hủy cũ không? Nếu có thì sau bao lâu? Hiện các bản ghi được giữ vô thời hạn.
4. Có cần đối chiếu chế độ khóa thật của Inventory với nhãn `lock_mode` mà Order ghi không (mục 11)?
5. Có đưa các chế độ `PESSIMISTIC`, `OPTIMISTIC`, `REDIS` và kiểm chứng đầu cuối với Inventory thật vào CI không? Hiện CI chỉ chạy `ATOMIC`, và test của Order dùng Inventory giả.

## 13. Cân nhắc kỹ thuật

- **Kiến trúc:** hai dịch vụ Spring Boot. Order là điểm vào cho client và gọi luân phiên hai bản sao Inventory dùng chung một DB. [ADR-002](docs/adr/ADR-002-service-boundaries.md)
- **Cơ sở dữ liệu:** mỗi dịch vụ một PostgreSQL và một bộ Flyway riêng. Hai DB liên kết bằng `productId` và `orderId`, không có khóa ngoại liên DB. [ADR-002](docs/adr/ADR-002-service-boundaries.md) · [Chuyển dữ liệu tồn kho](docs/CHUYEN_DU_LIEU_TON_KHO.md)
- **Idempotency:** hai tầng: unique index trên `Idempotency-Key` ở Order và unique `order_id` ở Inventory. [ADR-003](docs/adr/ADR-003-reservation-and-reconciliation.md) · [Vòng đời đơn hàng](docs/VONG_DOI_DON_HANG.md)
- **Đồng thời:** 5 chế độ khóa cấu hình theo triển khai, mặc định `ATOMIC`. [ADR-001](docs/adr/ADR-001-inventory-locking-strategies.md) · [Inventory Service](docs/INVENTORY_SERVICE.md)
- **Giao tiếp liên dịch vụ:** REST đồng bộ có timeout và retry hữu hạn. Kết quả chưa rõ được giải quyết bằng bộ đối soát và bù trừ. Không dùng giao dịch phân tán. [ADR-003](docs/adr/ADR-003-reservation-and-reconciliation.md)
- **Kiểm chứng:** Testcontainers với hai JVM thật cho Inventory; bộ chặn phản hồi chỉ nằm trong test classpath; diễn tập sự cố trên project Compose riêng. [Kiểm thử độ tin cậy](docs/KIEM_THU_DO_TIN_CAY.md) · [Benchmark](docs/benchmarks/README.md)
- **Triển khai:** Docker Compose cho chạy cục bộ, health check cho từng dịch vụ; CI trên GitHub Actions. [README](README.md)

## 14. Phụ lục

### 14.1 Thuật ngữ

| Thuật ngữ | Nghĩa |
| --- | --- |
| Reserve (giữ hàng) | Inventory ghi bản ghi giữ hàng và trừ kho cho một `orderId` trong cùng một transaction |
| Release (hoàn kho) | Inventory cộng lại kho cho bản ghi `RESERVED` và chuyển sang `RELEASED`, hoặc ghi dấu hủy nếu chưa có bản ghi |
| Tombstone (dấu hủy) | Bản ghi `RELEASED` tạo ra khi release đến trước reserve; chặn mọi lần trừ kho sau đó cho mã đơn này |
| Đối soát (reconcile) | Tác vụ định kỳ của Order: tra cứu Inventory để kết thúc đơn `PENDING`, hoặc hủy đơn quá hạn |
| `cancel_requested` | Cờ ý định hủy, được commit trước khi gọi release; chặn việc xác nhận đơn sau đó |
| Idempotency-Key | Khóa do client tạo cho một lần mua, dùng lại khi gửi lại yêu cầu |
| `orderId` | Mã đơn do Order cấp; dùng cho mọi lần reserve, tra cứu và release ở Inventory |
| Lost update (mất cập nhật) | Hai giao dịch cùng đọc một giá trị tồn cũ rồi ghi đè lên nhau; chế độ `NONE` cố ý tái hiện lỗi này |
| Chế độ khóa | `ATOMIC`, `PESSIMISTIC`, `OPTIMISTIC`, `REDIS`, `NONE`: cách Inventory trừ kho khi có tranh chấp |
| VU | Virtual user của k6; ở đây là số vòng gửi request chạy song song, vòng kín |
| mono / rest | Kiến trúc monolith tại `monolith-v1` / kiến trúc Order + Inventory giao tiếp REST |
| Chấp nhận/s, Xác nhận/s | Số phản hồi 200/201/202 mỗi giây; số đơn đã commit thành công mỗi giây |
| Profile `lab` | Profile Spring của Order, bật API reset kho và simulation |

### 14.2 Bảng trạng thái

**Đơn hàng (`OrderStatus`)**

| Trạng thái | Nghĩa |
| --- | --- |
| `PENDING` | Đã ghi đơn và giá mua; chưa biết kết quả giữ hàng, hoặc đang chờ hoàn tất hủy (`cancel_requested=true`) |
| `CONFIRMED` | Inventory đã xác nhận `RESERVED` khi đơn còn chờ và chưa có ý định hủy |
| `REJECTED` | Inventory trả `REJECTED` (`error_message = RESERVATION_REJECTED`) hoặc `RELEASED` (`CANCELLED`) |

**Giữ hàng (`Reservation.Status`)**

| Trạng thái | Nghĩa |
| --- | --- |
| `RESERVED` | Kho đã được trừ trong cùng transaction với bản ghi |
| `REJECTED` | Trạng thái cuối khi thiếu hàng, chưa có dòng kho hoặc lệch phiên bản; gửi lại vẫn nhận kết quả này |
| `RELEASED` | Trạng thái cuối khi đã hoàn kho, hoặc khi yêu cầu hủy đến trước lần trừ kho |

**Kết quả mô phỏng (`SimulationOutcome`)**

| Trạng thái | Nghĩa |
| --- | --- |
| `CONFIRMED`, `REJECTED`, `PENDING` | Trạng thái của đơn tại lúc `createOrder` trả về; không cập nhật sau đối soát |
| `ERROR` | Exception khi thực thi; được đếm vào `failedCount` |

### 14.3 ERD

ERD `order_db` theo migration cuối (V9). Cột `orders.id` và `products.id` liên kết với `inventory_db` chỉ qua giá trị, không có khóa ngoại.

![ERD order_db](diagrams/img/erd-order-db.png)

ERD `inventory_db` theo migration cuối (V3). `stock_reservations.product_id` không có khóa ngoại tới `inventory` vì bản ghi từ chối và dấu hủy có thể có trước dòng kho.

![ERD inventory_db](diagrams/img/erd-inventory-db.png)

### 14.4 API

**API mặc định của Order Service** (cổng 8080, mở trên `127.0.0.1`)

| Method | Path | Request chính | Mã HTTP |
| --- | --- | --- | --- |
| POST | `/api/v1/orders` | Header `Idempotency-Key` (1–64); `{productId, quantity 1..100, lockMode?}` | `201` đơn mới `CONFIRMED`; `200` gửi lại đơn `CONFIRMED`; `202` `PENDING`; `409` `REJECTED` hoặc khóa đã dùng với payload khác; `400` dữ liệu hoặc khóa sai, `lockMode` khác chế độ triển khai; `404` không có sản phẩm; `503` kho chưa khởi tạo |
| GET | `/api/v1/orders/{id}` | – | `200`; `404` |
| POST | `/api/v1/products` | `{name, price, initialStock}` | `201` có `stock`; `202` với `stock: null`; `400` |
| GET | `/api/v1/products/{id}` | – | `200`; `202` khi kho chưa khởi tạo; `404`; `503`/`502` khi không đọc được Inventory |
| GET | `/actuator/health`, `/actuator/info`, `/actuator/metrics`; `/swagger-ui.html`, `/api-docs` | – | Vận hành và tài liệu API |

**Tính năng phòng thí nghiệm của Order Service** (chỉ có khi `ORDER_PROFILES` chứa `lab`; **không thuộc API mặc định**)

| Method | Path | Request chính | Mã HTTP |
| --- | --- | --- | --- |
| POST | `/api/v1/products/{id}/inventory/reset` | `{newStock ≥ 0}` | `200`; `404`; `409`; `503` |
| POST | `/api/v1/simulations` | `{productId, initialStock ≥ 0, concurrentUsers 1..200, lockMode?}` | `201`; `400`; `404` |
| GET | `/api/v1/simulations/{id}` | – | `200`; `404` |
| GET | `/api/v1/simulations/{id}/requests` | – | `200`; `404` |

**API nội bộ của Inventory Service** (cổng 8081, chỉ trong mạng Docker; prefix `/internal/v1`)

| Method | Path | Request | Mã HTTP |
| --- | --- | --- | --- |
| POST | `/internal/v1/reservations` | `{orderId > 0, productId > 0, quantity > 0}` | `200` `{orderId, productId, quantity, status}`; `409` payload khác; `400`; `503` (REDIS) |
| GET | `/internal/v1/reservations/{orderId}` | – | `200`; `404` chưa có bản ghi; `400` |
| POST | `/internal/v1/reservations/{orderId}/release` | `{productId, quantity}` | `200`; `409`; `400`; `503` (REDIS) |
| POST | `/internal/v1/inventory/{productId}/initialize` | `{stock ≥ 0}` | `200` `{productId, stock, version}`; `409` |
| GET | `/internal/v1/inventory/{productId}` | – | `200` `{productId, stock, version}`; `404` |
| PUT | `/internal/v1/inventory/{productId}` | `{stock ≥ 0}` | `200`; `409` nếu tràn khi hoàn kho; `503` (REDIS). Dùng cho reset kho ở profile `lab` |

### 14.5 Khác biệt với `main`, ADR lịch sử và sai lệch tài liệu – code

**Khác biệt so với `main`** (`git diff --stat main...feature/hardening`: 647 tệp, 27532 dòng thêm, 2480 dòng xóa; phần lớn là dữ liệu đo trong `load-test/results/`)

- `main` dừng ở `02f2d99`, trước 15 commit của nhánh này. `main` chưa có `ATOMIC`, chưa có mốc `monolith-v1`.
- `main` là monolith ở thư mục gốc `src/` với 4 chế độ khóa (`NoLockStrategy`, `OptimisticLockStrategy`, `PessimisticLockStrategy`, `RedisLockStrategy`), migration V1–V6 và entity `Inventory` trong cùng DB.
- Nhánh này xóa `src/` gốc, chuyển mã sang `services/order-service` và thêm `services/inventory-service`. Nhánh thêm migration Order V7–V9, migration Inventory V1–V3, `docker-compose.inventory.yml`, toàn bộ `docs/` (ADR-001..003 và 4 tài liệu tiếng Việt), `load-test/benchmark/`, `scripts/reliability/`, `scripts/smoke-orders.py`. Nhánh sửa `README.md`, `docker-compose.yml`, `Dockerfile`, `pom.xml` (thành multi-module) và hai workflow CI.

**ADR mang tính lịch sử** (ADR-001 ghi phạm vi là ứng dụng một dịch vụ; đây là bản ghi quyết định tại thời điểm đó)

| Mã | Nội dung ADR | Điểm không còn khớp code hiện tại |
| --- | --- | --- |
| L1 | `ATOMIC` dùng JPA `@Modifying`, `update_at` lấy từ `Instant.now()`, ném `ProductNotFoundException`/`InsufficientStockException` | Inventory dùng `JdbcClient`, `update_at = NOW()` (đồng hồ DB); trừ kho thất bại trả `false` và bản ghi thành `REJECTED`, không ném exception |
| L2 | "Redis still initializes at application startup" | Redisson chỉ được tạo khi `inventory.lock-mode=REDIS` và kết nối lazy |
| L3 | Simulation, k6 và GitHub Actions hỗ trợ cả 5 chế độ | Simulation chỉ nhận chế độ đang triển khai; Compose khóa `NONE`; workflow k6 checkout tag `monolith-v1` |
| L9 | Chiến lược `ATOMIC` gồm một lệnh ghi và một lệnh đọc lại Inventory | Inventory hiện tại không đọc lại sau lệnh ghi `ATOMIC` |

`multi-instance.md` tự ghi là tài liệu lịch sử của `monolith-v1`. Mô tả compose (`app-a`/`app-b` ở 8080/8081) trong file đó là của mốc ấy.

**Sai lệch tài liệu – code** (README/docs mô tả kiến trúc hiện tại)

Không phát hiện mô tả sai. Các chi tiết code dưới đây chưa được docs nêu:
- `inventory.retries` chỉ nhận giá trị 0..2 (`ReservationClient.java:23`).
- Order gửi `X-Request-Id` sang Inventory, nhưng Inventory không đọc hay ghi log header này (`InventoryHttp.java:38-39`).
- Các script k6 ở `load-test/*.js` (trừ `multi-instance.js`) không gửi `Idempotency-Key`. Order hiện tại sẽ trả `400` cho các script này; chúng chỉ dùng với workflow chạy trên tag `monolith-v1`.

### 14.6 Truy vết nguồn

Viết tắt: `O/` = `services/order-service/src/main/java/com/hthien/flash_sale/`; `I/` = `services/inventory-service/src/main/java/com/hthien/inventory/`; `OSIT` = `OrderServiceIntegrationTest`; `RIT` = `ReservationIntegrationTest`; `R/` = `load-test/results/reliability/`. Loại bằng chứng: `Test tự động – CI`, `Test tự động – ngoài CI`, `Script + kết quả đã lưu` (kèm đường dẫn kết quả), `Chưa có bằng chứng`. CI chỉ chạy `ATOMIC`; `OSIT` dùng Inventory giả.

| Mục PRD | File nguồn | Bằng chứng |
| --- | --- | --- |
| FR-01 | `O/controller/ProductController.java:25-43`; `O/service/ProductService.java:24-28,60-67`; `CreateProductRequest.java` | Test tự động – CI: `StockProvisioningIntegrationTest` (Order, mock `StockClient`) |
| FR-02 | `ProductController.java:33-43`; `ProductService.java:30-34`; `O/client/StockClient.java` | Chưa có bằng chứng (không có test riêng cho đọc sản phẩm thành công) |
| FR-03 | `I/service/ReservationService.java:73-80`; `I/repository/InventoryRepository.java:59-69`; `ProductRepository.acknowledgeInitialization` | Test tự động – CI: `RIT.initializationReplayAfterPurchaseCannotRestoreConsumedStock` |
| FR-04 | `ProductService.java:44-54` | Test tự động – CI: `StockProvisioningIntegrationTest` |
| FR-05 | `O/service/OrderService.java:55-66` | Chưa có bằng chứng (không có test cho nhánh `503`; lượt chạy thử ngày 24/11/2026 trong `CHUYEN_DU_LIEU_TON_KHO.md` không lưu tệp kết quả) |
| FR-06 | `OM/V8__order_lifecycle.sql`, `OM/V9__transfer_stock_initialization.sql` | Test tự động – CI: `AtomicMigrationIntegrationTest`; Script + kết quả đã lưu: `R/restore-tag.json` |
| FR-07 | `O/controller/OrderController.java:17-27`; `CreateOrderRequest.java`; `OrderService.java:39-41`; `GlobalExceptionHandler.java` | Test tự động – CI: `OSIT.invalidAndMissingProductRequestsLeaveBothSidesUntouched`, `fractionalIdentifiersAndQuantitiesCannotCreateAnOrder` |
| FR-08 | `OrderService.java:69-72`; `OM/V4` | Test tự động – CI: `OSIT.confirmedAndInsufficientAndReplayedOrdersPreservePriceAndPayload`, `failureToPersistItemRollsBackOrderBeforeInventoryCallAndAllowsRetry` |
| FR-09 | `ReservationService.java:35-46`; `I/controller/InventoryController.java:27-30` | Test tự động – CI: `RIT.distinctOrdersNeverOversell…`, `twentyBuyersAcrossProcesses…` |
| FR-10 | `OrderController.java:21-26` | Test tự động – CI: `OSIT.confirmedAndInsufficient…` |
| FR-11 | `OrderController.java:29-30`; `OrderService.java:84-87` | Chưa có bằng chứng (`scripts/smoke-orders.py` có gọi endpoint này nhưng không lưu kết quả) |
| FR-12 | `OrderService.java:50-82`; `OM/V3:21-23` | Test tự động – CI: `OSIT.twoPayloadsContending…`, `concurrentRetriesCreateOneSnapshotAndOneReservation`; Script + kết quả đã lưu: `R/restore.json` |
| FR-13 | `I/repository/ReservationRepository.java:17-21`; `ReservationService.java:35-38,96-101` | Test tự động – CI: `RIT.duplicateReserveAndRelease…`, `concurrentPayloadMismatch…` |
| FR-14 | `O/client/ReservationClient.java:22-24,39-66`; `O/client/InventoryHttp.java:20-31` | Test tự động – CI: `OSIT.readTimeoutAfterReservationCommit…`, `missingReservationBeforeDeadline…` |
| FR-15 | `ReservationClient.java:39-55`; `InventoryHttp.java:34-44` | Test tự động – CI: `OSIT.invalidSuccessResponsesLeaveOrdersPendingUntilVerified`, `staleSuccessfulPurchaseReply…` (kiểm `idle in transaction`) |
| FR-16 | `OrderService.java:103-127` | Test tự động – CI: `OSIT.missingReservationBeforeDeadline…`, `commitWithLostResponsesRecovers…`; Script + kết quả đã lưu: `R/faults.json` |
| FR-17 | `OrderService.java:113-124` | Test tự động – CI: `OSIT.missingReservationAndUnconfirmedCancellation…`, `staleSuccessfulPurchaseReply…`; Script + kết quả đã lưu: `R/faults.json` (`lost_release`) |
| FR-18 | `ReservationService.java:48-61`; `ReservationRepository.java:30-33`; `InventoryRepository.java:50-57` | Test tự động – CI: `RIT.duplicateReserveAndRelease…`, `racingReserveAndRelease…` |
| FR-19 | `ReservationService.java:49-51` | Test tự động – CI: `RIT.rejectionAndReleaseBeforeReservePersist…` |
| FR-20 | `OrderService.java:89-101` | Test tự động – CI: `OSIT.staleSuccessfulPurchaseReply…` |
| FR-21 | `I/concurrency/InventoryLockStrategy.java:43-46`; `InventoryRepository.java:31-36` | Test tự động – CI: toàn bộ `RIT` ở `ATOMIC` |
| FR-22 | `InventoryLockStrategy.java:48-67`; `InventoryRepository.java:22,38-43` | Test tự động – ngoài CI: `RIT` với `-Dinventory.test.lock-mode=PESSIMISTIC/OPTIMISTIC`; Script + kết quả đã lưu: `R/suite-PESSIMISTIC.txt`, `R/suite-OPTIMISTIC.txt` |
| FR-23 | `InventoryLockStrategy.java:70-96`; `I/config/RedisConfig.java` | Test tự động – ngoài CI: `RIT.redisLockIsHeldThroughDatabaseCommit`, `redisOutage…` (REDIS); Script + kết quả đã lưu: `R/suite-REDIS.txt`, `R/redis-recovery.json` |
| FR-24 | `InventoryLockStrategy.java:34-36,55-65`; `docker-compose.inventory.yml:13` | Test tự động – ngoài CI: `RIT.unsafeLabModeCanCommitMoreReservationsThanStock`; Script + kết quả đã lưu: `R/suite-NONE.txt` |
| FR-25 | `OrderService.java:33,53-54,77`; `docker-compose.yml:35` | Test tự động – CI: `OSIT.invalidAndMissingProductRequests…` (`lockMode: NONE` → 400) |
| FR-26 | `O/config/RequestCorrelationFilter.java`; `O/exception/ErrorResponse.java`; `application.yaml:48-53` | Test tự động – CI: `RequestCorrelationIntegrationTest`, `SimulationWorkersIntegrationTest` |
| FR-27 | `O/controller/LabStockController.java`; `ProductService.java:36-42`; `ReservationService.java:82-94` | Test tự động – CI: `RIT.validationAndAdminResetPreserveRoomForRelease` (phía Inventory); phía Order: Chưa có |
| FR-28 | `O/controller/SimulationController.java:22-37`; `O/service/SimulationService.java:58-260` | Test tự động – CI: `SimulationWorkersIntegrationTest` (mock client) |
| FR-29 | `SimulationController.java:39-53`; `SimulationService.java:274-295` | Test tự động – CI: `SimulationWorkersIntegrationTest` (gọi `getSimulation`); `/requests`: Chưa có |
| NFR-01 | `IM/V1__create_inventory.sql` | Test tự động – CI: `RIT.negativeStockIsRejectedByPostgres`; Script + kết quả đã lưu: `purchase-matrix/results.json` |
| NFR-02 | `IM/V2__create_stock_reservations.sql` | Test tự động – CI: `RIT.duplicateReserveAndRelease…` |
| NFR-03 | `ReservationService.java:26-33` | Test tự động – CI: `RIT.commitFailureRollsBackBothReserveAndRelease` |
| NFR-04 | `OM/V3:21-23`; `OrderService.java:40-41` | Test tự động – CI: `OSIT.concurrentRetries…`; Script + kết quả đã lưu: `R/restore.json` |
| NFR-05 | `OrderService.java:42-46,113-127`; `OM/V8` | Test tự động – CI: `OSIT.commitWithLostResponsesRecovers…`; Script + kết quả đã lưu: `R/faults.json` |
| NFR-06 | `InventoryHttp.java:20-31`; `ReservationClient.java:22-24,62`; `InventoryLockStrategy.java:32` | Test tự động – CI: `OSIT.readTimeoutAfterReservationCommit…` |
| NFR-07 | `docs/KIEM_THU_DO_TIN_CAY.md:44-46`; `scripts/reliability/faults.py:186` | Script + kết quả đã lưu: `R/faults.json`, `R/faults-repeat.json` |
| NFR-08 | `RedisConfig.java`; `docker-compose.inventory.yml:15-17` | Test tự động – CI: `RIT.redisOutage…` (nhánh ATOMIC); Script + kết quả đã lưu: `R/cold-start-after.json`, `R/redis-recovery.json` |
| NFR-09 | `load-test/benchmark/run.py`, `purchase.js`, `compose.yml` | Script + kết quả đã lưu: `load-test/results/purchase-matrix/results.json` |
| NFR-10 | `load-test/benchmark/prepare.sh`, `run.py`, `report.py`, `archive.py` | Script + kết quả đã lưu: `purchase-matrix/environment.json`, `application.sha256` |
| NFR-11 | `OM/*`, `IM/*`; `services/order-service/src/main/resources/application.yaml:20-34` | Test tự động – CI: `AtomicMigrationIntegrationTest` |
| NFR-12 | `.github/workflows/ci.yml` | Script + kết quả đã lưu: `R/reactor.txt` |
| NFR-13 | `docker-compose.yml`, `docker-compose.inventory.yml`, `Dockerfile` | Chưa có bằng chứng (không có test tự động cho cấu hình Compose; `scripts/smoke-orders.py` không lưu kết quả) |
| NFR-14 | `RequestCorrelationFilter.java` | Test tự động – CI: `RequestCorrelationIntegrationTest` |
| NFR-15 | cả hai `application.yaml` (`accept-float-as-int: false`); `GlobalExceptionHandler.java:37-41` | Test tự động – CI: `OSIT.fractionalIdentifiers…`, `RIT.validationAndAdminReset…`; Script + kết quả đã lưu: `R/fractional-before.txt` |
| NFR-16 | `scripts/reliability/restore_pair.py`, `verify_databases.py`; `docs/KIEM_THU_DO_TIN_CAY.md:35-42` | Script + kết quả đã lưu: `R/restore.json`, `R/restore-tag.json`, `R/verifier.txt` |
| AC-01 | `InventoryLockStrategy.java`; `ReservationService.java` | Test tự động – CI (ATOMIC) / Test tự động – ngoài CI (chế độ khác): `RIT.distinctOrdersNeverOversell…`, `twentyBuyersAcrossProcesses…` |
| AC-02 | `OrderService.java:50-82` | Test tự động – CI: `OSIT.confirmedAndInsufficient…`, `concurrentRetries…` |
| AC-03 | `OrderService.java:76-82` | Test tự động – CI: `OSIT.confirmedAndInsufficient…`, `twoPayloadsContending…` |
| AC-04 | `ReservationService.java:42-44`; `OrderService.java:92-100` | Test tự động – CI: `OSIT.confirmedAndInsufficient…`, `RIT.rejectionAndReleaseBeforeReserve…` |
| AC-05 | `ReservationClient.java`; `OrderService.java:103-127` | Test tự động – CI: `OSIT.readTimeoutAfterReservationCommit…`, `commitWithLostResponses…`; Script + kết quả đã lưu: `R/faults.json` |
| AC-06 | `OrderService.java:113-126` | Test tự động – CI: `OSIT.missingReservationAndUnconfirmedCancellation…`; Script + kết quả đã lưu: `R/faults.json` |
| AC-07 | `ReservationService.java:37-38,49-51`; `OrderService.java:99` | Test tự động – CI: `RIT.rejectionAndReleaseBeforeReserve…`, `racingReserveAndRelease…`, `OSIT.staleSuccessfulPurchaseReply…` |
| AC-08 | `ReservationService.java:48-61` | Test tự động – CI: `RIT.duplicateReserveAndRelease…` |
| AC-09 | `ReservationService.java:26-33` | Test tự động – CI: `RIT.commitFailureRollsBack…` |
| AC-10 | `InventoryLockStrategy.java:70-96` | Test tự động – CI (ATOMIC) / Test tự động – ngoài CI (REDIS): `RIT.redisOutage…`; Script + kết quả đã lưu: `R/redis-recovery.json` |
| Sơ đồ 6.1 `use-case` | Các controller ở `O/controller/`, `I/controller/InventoryController.java`; `OrderService.java:103`; `ProductService.java:44`; `SimulationService.java:72,229` | Như FR tương ứng |
| Sơ đồ 6.2 `activity-purchase` | `OrderController.java`; `OrderService.java:39-101`; `ReservationService.java:35-46` | Như FR-07..FR-12 |
| Sơ đồ 6.3 `activity-lock-modes` | `InventoryLockStrategy.java`; `ReservationService.java:35-46`; `InventoryRepository.java` | Như FR-21..FR-24 |
| Sơ đồ 6.4 `sequence-idempotency` | `OrderService.java:39-82`; `ReservationService.java:35-46` | Như AC-02, AC-03 |
| Sơ đồ 6.5 `sequence-out-of-stock` | `ReservationService.java:42-44`; `OrderService.java:92-100` | Như AC-04 |
| Sơ đồ 6.6 `activity-reconcile`, `sequence-timeout-reconcile` | `OrderService.java:103-127`; `ReservationClient.java` | Như AC-05 |
| Sơ đồ 6.7 `sequence-cancel-release` | `OrderService.java:113-126`; `ReservationService.java:48-61` | Như AC-06, AC-07, AC-08 |
| Sơ đồ 6.8 `sequence-redis` | `InventoryLockStrategy.java:70-96`; `RedisConfig.java` | Như FR-23 |
| Sơ đồ 6.9 `state-order` | `O/enums/OrderStatus.java`; `OrderService.java:55-60,89-127`; `OM/V8` | Như FR-17, FR-20 |
| Sơ đồ 6.10 `state-reservation` | `I/model/Reservation.java`; `ReservationService.java:35-61`; `IM/V2` | Như FR-13, FR-18, FR-19 |
| Sơ đồ 6.11 `sequence-simulation` | `SimulationController.java`; `SimulationService.java:58-260`; `SimulationRunResponse.java` | Như FR-28 |
| Sơ đồ 14.3 `erd-order-db`, `erd-inventory-db` | `OM/V1..V9`; `IM/V1..V3` | Test tự động – CI: `AtomicMigrationIntegrationTest`; Flyway chạy trong mọi test tích hợp |
| Số liệu 8.1 (benchmark) | `README.md:72`; `docs/benchmarks/README.md:58-65` | Script + kết quả đã lưu: `load-test/results/purchase-matrix/results.json` (đã tính lại: 72 lượt, 237961 request, 0 issue, 0 `PENDING`, 0 HTTP 202) |
| Số liệu 8.1 (diễn tập) | `docs/KIEM_THU_DO_TIN_CAY.md:77-103` | Script + kết quả đã lưu: `R/faults.json`, `R/faults-repeat.json`, `R/restore-tag.json`, `R/redis-recovery.json`, `R/cold-start-after.json`, `R/reactor.txt`, `R/suite-*.txt` |
| Số liệu 8.2 | `docs/benchmarks/README.md:5-14,29-61` (sinh bởi `load-test/benchmark/report.py`) | Script + kết quả đã lưu: `purchase-matrix/results.json`, `environment.json` |
| 8.3 | `docs/benchmarks/README.md:14,63-65`; `README.md:82`; `KIEM_THU_DO_TIN_CAY.md:95` | – |
| 8.4 | `docs/adr/ADR-001-inventory-locking-strategies.md:15-50`; `README.md:25` | – |
| Mục 9 | `git log`; `git rev-parse monolith-v1` = `3ae96ef`; `ADR-001:50`; `multi-instance.md`; `load-test/results/*/VERIFICATION.md` | – |

### 14.7 Phân loại ưu tiên

Đây là phân loại của tác giả PRD; repo không gán ưu tiên. Tiêu chí:

| Ưu tiên | Tiêu chí | FR |
| --- | --- | --- |
| P0 | Trực tiếp bảo đảm một lần mua không bán vượt tồn, không trừ kho lặp và luôn đi tới trạng thái cuối, ở cấu hình mặc định | FR-07..FR-21 |
| P1 | Cần để chuẩn bị dữ liệu, vận hành, quan sát, hoặc là chế độ khóa thay thế an toàn chọn qua cấu hình | FR-01..FR-06, FR-22, FR-23, FR-25, FR-26 |
| P2 | Chỉ có ở profile `lab`, hoặc là chế độ không an toàn bị tắt mặc định | FR-24, FR-27..FR-29 |
