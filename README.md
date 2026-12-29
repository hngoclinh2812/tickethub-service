# TicketHub – Order service

Backend bán vé TicketHub cho chuyên đề tốt nghiệp về load balancing trên AWS. Backend đã được tách thành 4 service
(các folder cạnh nhau, xem `docs/ke-hoach-tach-service.md`):

| Service | Folder | Port | Vai trò |
|---|---|---|---|
| **order** | `tickethub-service` (repo này) | 8080 | Sự kiện, đặt vé, giữ vé, điều phối thanh toán / hủy / trả vé |
| auth | `tickethub-auth-service` | 8081 | Đăng ký, đăng nhập, ký JWT |
| payment | `tickethub-payment-service` | 8082 | Đọc queue `payments`, mô phỏng thanh toán 2-3 giây |
| refund | `tickethub-refund-service` | 8083 | Đọc queue `refunds`, mô phỏng hoàn tiền 2-3 giây |

Order service đóng nhiều vai:

- **Producer:** nhận `POST /api/orders`, lưu đơn `PENDING`, gửi `orderId` lên SQS `orders`, trả `202` ngay. Tương tự `pay`/`cancel` gửi yêu cầu sang `payments`/`refunds`.
- **Consumer:** `@SqsListener` nhận `orders` (trừ vé, đổi đơn thành `CONFIRMED`/`FAILED`) và `order-results` (kết quả thanh toán / hoàn tiền).
- **Resource server:** tự kiểm tra JWT do auth-service ký (HS256, secret dùng chung `JWT_SECRET`).

Mọi instance sau ALB đều chạy đủ các vai, nên đơn có thể được nhận ở instance này và xử lý ở instance khác.

## Tech stack

Java 21 · Spring Boot 4 · Spring Data JPA · Flyway · PostgreSQL · Spring Cloud AWS (SQS) · Spring Security (OAuth2 Resource Server)

## Trạng thái đơn

```
PENDING ──► CONFIRMED (đã giữ vé) ──► PAYING ──► PAID ──► REFUNDING ──► REFUNDED (+ cộng lại vé)
   │              │                     │
   └─► FAILED     └─► CANCELLED         └─► (thanh toán lỗi) quay về CONFIRMED
                      (+ cộng lại vé)
```

## Queue

| Queue | Gửi | Nhận | Nội dung |
|---|---|---|---|
| `orders.fifo` | order | order | `"<orderId>"`, MessageGroupId `event-<eventId>`, DeduplicationId `<orderId>` |
| `payments` | order | payment | `{"orderId": "...", "amount": 700000}` |
| `refunds` | order | refund | `{"orderId": "...", "amount": 700000}` |
| `order-results` | payment, refund | order | `{"orderId": "...", "type": "PAYMENT" \| "REFUND", "success": true, "instanceId": "...", "az": "..."}` |

Mỗi queue có một DLQ (`<tên>-dlq`, riêng `orders` là `orders-dlq.fifo`; maxReceive 3), visibility timeout 30s.

**Vì sao `orders` là FIFO:** các đơn cùng sự kiện nằm chung một message group, nên SQS giao lần lượt từng đợt cho một consumer; chưa xử lý xong đợt trước thì không instance nào nhận được đơn tiếp theo của sự kiện đó. Đơn vào queue trước được xét trước, và không còn nhiều transaction cùng tranh khoá dòng `events` của một sự kiện hot. Các sự kiện khác nhau là các group khác nhau nên vẫn chạy song song trên nhiều instance. Câu `UPDATE ... WHERE remaining >= qty` vẫn giữ làm lớp an toàn chống bán vượt. "Đến trước" tính theo lúc message vào queue (sau khi lưu đơn), không phải `createdAt` của đơn. Message JSON gửi **không** kèm header kiểu Java, bên nhận đọc theo kiểu tham số của `@SqsListener`, nên các service không cần dùng chung class.

## API

| Method | Path | Mô tả |
|---|---|---|
| GET | `/api/events` | Danh sách sự kiện (công khai) |
| GET | `/api/events/{id}` | Một sự kiện (số vé còn lại) |
| POST | `/api/events/reset` | Cần JWT. Đặt lại mọi sự kiện về 50/50 vé, trả danh sách sự kiện. Không đụng tới đơn đã có |
| POST | `/api/orders` | Cần JWT. `{eventId, quantity}` → `202 {orderId, instanceId, az}` |
| GET | `/api/orders` | Cần JWT. 50 đơn mới nhất của tôi |
| GET | `/api/orders/{id}` | Cần JWT. Chi tiết đơn; đơn của người khác trả `404` |
| POST | `/api/orders/{id}/pay` | Cần JWT. `CONFIRMED` → `PAYING`, `202`; trạng thái khác `409` |
| POST | `/api/orders/{id}/cancel` | Cần JWT. `CONFIRMED` → `CANCELLED` (`200`); `PAID` → `REFUNDING` (`202`); khác `409` |
| GET | `/api/whoami` | `{instanceId, az, timestamp}` |
| GET | `/actuator/health` | Health check cho ALB |

Chi tiết đơn: `{orderId, status, eventId, quantity, amount, createdAt, instanceId, az, paidBy, paidAz, refundedBy, refundedAz}`. `instanceId` là instance order đã giữ vé, `paidBy`/`refundedBy` là instance payment/refund đã xử lý.

Mọi response có header `X-Instance-Id` và `X-Az`. Lỗi trả về dạng `ProblemDetail` (RFC 9457).

Họ tên, email, SĐT của người mua lấy từ claim `name`, `email`, `phone` trong JWT, không nhận từ body. `quantity` từ 1 đến 4.

## Chống bán vượt vé

1. Consumer khoá dòng đơn hàng (`SELECT … FOR UPDATE`). Nếu SQS giao trùng message, consumer thứ hai phải chờ, rồi thấy đơn không còn `PENDING` và bỏ qua.
2. Trừ vé bằng một câu `UPDATE events SET remaining = remaining - :qty WHERE id = :id AND remaining >= :qty`. Chỉ thành công khi còn đủ vé.
3. Bảng `events` có `CHECK (remaining >= 0)` làm chốt chặn cuối.
4. Message chỉ được gửi **sau khi** đơn đã commit, nên consumer luôn tìm thấy đơn. Gửi lỗi thì đơn chuyển `FAILED` và API trả `503`.
5. Xử lý lỗi ngoài ý muốn → exception → SQS giao lại sau visibility timeout; quá 3 lần thì message vào DLQ.
6. Hủy đơn và hoàn tiền cộng lại vé bằng `UPDATE ... WHERE remaining + :qty <= total`, trong cùng transaction với việc đổi trạng thái đơn.
7. Reset vé (`POST /api/events/reset`) tăng `events.sale_round`. Đơn ghi lại đợt bán lúc giữ vé; đơn của đợt cũ vẫn hủy / hoàn tiền được nhưng không cộng vé vào đợt mới.

## Thanh toán, hủy đơn, trả vé

1. `pay`/`cancel` khoá đơn `FOR UPDATE`, đổi sang `PAYING`/`REFUNDING` rồi **commit trước** khi gửi message. Gửi lỗi thì trả đơn về trạng thái cũ và API trả `503`.
2. Kết quả từ `order-results` chỉ được áp dụng khi đơn còn đúng `PAYING`/`REFUNDING`. Message trùng đến sau thấy trạng thái đã đổi và bị bỏ qua.
3. Payment/refund-service không lưu trạng thái; nhận trùng thì chỉ mô phỏng thêm một lần, kết quả thứ hai bị bỏ qua ở bước 2.
4. Giới hạn đã biết: nếu message vào DLQ, đơn kẹt ở `PAYING`/`REFUNDING`. Chấp nhận cho đồ án.

## Chạy local

Có hai cách:

- **Nhanh nhất, không cần AWS:** `docker compose --profile app up -d --build` chạy Postgres, ElasticMQ (SQS giả lập, tạo sẵn các queue `-dev`) và cả 4 service. Bỏ qua mục 1 và 2 bên dưới.
- **Chạy bằng mvnw trên máy** (debug trong IDE): Postgres trong Docker, SQS dùng **queue thật trên AWS** riêng cho dev (`orders-dev.fifo`, `payments-dev`, `refunds-dev`, `order-results-dev`). Không dùng chung queue với môi trường AWS: consumer trên laptop sẽ lấy mất message của đơn tạo trên AWS.

### 1. Tạo queue dev trên AWS (một lần)

Vào **SQS Console**, chọn region `ap-southeast-1` (Singapore):

Queue giữ vé là FIFO:

1. **Create queue** → **FIFO** → tên `orders-dev-dlq.fifo` → giữ mặc định → Create.
2. **Create queue** → **FIFO** → tên `orders-dev.fifo`:
   - Visibility timeout: `30 seconds`
   - Content-based deduplication: tắt (app tự gửi DeduplicationId = orderId)
   - Dead-letter queue: **Enabled**, chọn `orders-dev-dlq.fifo`, Maximum receives `3`
   - Create.

Làm lần lượt cho `payments-dev`, `refunds-dev`, `order-results-dev` (Standard):

1. **Create queue** → Standard → tên `<queue>-dlq` → giữ mặc định → Create.
2. **Create queue** → Standard → tên `<queue>`:
   - Visibility timeout: `30 seconds`
   - Dead-letter queue: **Enabled**, chọn `<queue>-dlq`, Maximum receives `3`
   - Create.

### 2. Cấp quyền cho laptop (một lần)

Tạo IAM user (ví dụ `tickethub-dev`) với policy chỉ cho phép thao tác trên queue dev:

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Action": [
      "sqs:SendMessage", "sqs:ReceiveMessage", "sqs:DeleteMessage",
      "sqs:ChangeMessageVisibility", "sqs:GetQueueUrl", "sqs:GetQueueAttributes"
    ],
    "Resource": [
      "arn:aws:sqs:ap-southeast-1:<ACCOUNT_ID>:orders-dev.fifo",
      "arn:aws:sqs:ap-southeast-1:<ACCOUNT_ID>:payments-dev",
      "arn:aws:sqs:ap-southeast-1:<ACCOUNT_ID>:refunds-dev",
      "arn:aws:sqs:ap-southeast-1:<ACCOUNT_ID>:order-results-dev"
    ]
  }]
}
```

Tạo access key cho user đó, rồi trên máy chạy:

```bash
aws configure
# AWS Access Key ID / Secret Access Key: key vừa tạo
# Default region name: ap-southeast-1
```

App đọc credentials từ `~/.aws` qua default credential chain. Không ghi key vào code hay file cấu hình của repo.

### 3. Chạy Postgres và các service

```bash
docker compose up -d                 # Postgres 17 ở localhost:5432
./mvnw spring-boot:run               # order service, Windows: .\mvnw.cmd spring-boot:run
# Mở thêm terminal cho từng service cần dùng:
cd ../tickethub-auth-service    && ./mvnw spring-boot:run   # 8081
cd ../tickethub-payment-service && ./mvnw spring-boot:run   # 8082
cd ../tickethub-refund-service  && ./mvnw spring-boot:run   # 8083
```

Các service chạy với profile `local` (mặc định). Flyway của order service tạo bảng và seed 6 sự kiện; Flyway của auth tạo schema `auth` và user demo `demo@tickethub.local` / `demo123`. Ở profile `local`, auth và order dùng chung một `JWT_SECRET` mặc định cho dev.

Ba folder service mới cần thư mục `.mvn` để `mvnw` chạy: copy `tickethub-service/.mvn` sang nếu chưa có.

Thử nhanh:

```bash
curl http://localhost:8080/api/events
TOKEN=$(curl -s -X POST localhost:8081/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"demo@tickethub.local","password":"demo123"}' | jq -r .accessToken)
curl -X POST localhost:8080/api/orders -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"eventId":2,"quantity":1}'
```

### Chạy 2 instance trên một máy

Để thấy đơn được nhận ở một instance và xử lý ở instance khác:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --app.instance-id=local-2"
```

Hai instance cùng lắng nghe `orders-dev.fifo`. Đơn của các sự kiện khác nhau được chia cho cả hai; đơn cùng một sự kiện cũng có thể luân phiên giữa hai instance, nhưng luôn theo từng đợt nối tiếp nhau, không bao giờ hai instance cùng xử lý một sự kiện một lúc.

### Chạy FE cùng BE

Trong repo `tickethub-fe`, chạy `pnpm dev`. Vite proxy `/api/auth` về `localhost:8081` và `/api` còn lại về `localhost:8080`.

## Cấu hình

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | `local` hoặc `aws` |
| `AWS_REGION` | `ap-southeast-1` | Region của SQS |
| `APP_QUEUE` | `orders-dev.fifo` (local), `orders.fifo` (aws) | Queue giữ vé (FIFO, tên phải có đuôi `.fifo`) |
| `APP_PAYMENTS_QUEUE` | `payments-dev` / `payments` | Queue yêu cầu thanh toán |
| `APP_REFUNDS_QUEUE` | `refunds-dev` / `refunds` | Queue yêu cầu hoàn tiền |
| `APP_RESULTS_QUEUE` | `order-results-dev` / `order-results` | Queue kết quả thanh toán / hoàn tiền |
| `JWT_SECRET` | secret dev (local), **bắt buộc** (aws) | Secret HS256, phải giống auth-service, tối thiểu 32 ký tự |
| `INSTANCE_ID` | (trống) | Ghi đè tên instance; trống thì lấy từ EC2 metadata hoặc hostname |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | –, `5432`, `tickethub` | Chỉ profile `aws` (RDS) |
| `DB_USER`, `DB_PASSWORD` | – | Chỉ profile `aws` |

Trên EC2, credentials AWS lấy từ IAM Role gắn vào instance, không cần access key.

## Build và Docker

```bash
./mvnw clean package -DskipTests     # target/tickethub-service-0.0.1-SNAPSHOT.jar
docker build -t tickethub-service .  # image để push lên ECR, mặc định profile aws
```

## Cấu trúc

```
src/main/java/com/cdtn/tickethub/
├── common/      # exception trả về ProblemDetail
├── infra/       # InstanceInfo (EC2 metadata), header X-Instance-Id, /api/whoami
├── event/       # sự kiện: entity, repository (trừ vé nguyên tử), controller
├── order/       # đơn hàng: entity + trạng thái, API tạo/xem/thanh toán/hủy đơn
├── security/    # kiểm tra JWT (resource server), phân quyền endpoint
└── messaging/   # SQS: OrderPublisher (producer), OrderListener + OrderProcessor (giữ vé),
                 # ResultListener (kết quả thanh toán / hoàn tiền), Messages (JSON)
src/main/resources/
├── application.yml, application-local.yml, application-aws.yml
└── db/migration/   # V1 tạo bảng, V2 seed sự kiện, V3 thanh toán / hủy / user_id, V4 mặc định 50 vé + reset
```

## Việc còn lại

### Chạy thử lần đầu

Đã chạy thử đủ 4 service với Postgres + ElasticMQ (chưa thử với SQS thật trên AWS):

- [x] Spring Cloud AWS `4.1.1` chạy được với Spring Boot `4.0.9` (`SqsTemplate`, `@SqsListener`, message JSON).
- [x] `queue-not-found-strategy: fail` có hiệu lực: sai tên queue thì app dừng với `QueueDoesNotExistException`, không tự tạo queue.
- [x] Đặt vé `PENDING` → `CONFIRMED`; bắn 10 đơn vào Flash Sale (5 vé) chỉ đúng 5 đơn được giữ, `remaining = 0`.
- [x] Thanh toán → `PAID`, trả vé → `REFUNDED` và cộng lại vé; hủy đơn chưa thanh toán → `CANCELLED` và cộng lại vé.
- [x] Migration V3 chạy trên DB đã có đơn cũ (đơn cũ được tính lại `amount`, `user_id` để trống).
- [x] Không token → `401`; đơn của người khác → `404`; thanh toán đơn không ở `CONFIRMED` → `409`.
- [x] Tắt payment-service: đơn nằm ở `PAYING`, bật lại thì xử lý tiếp; 2 instance payment chia nhau message.
- [ ] Tạo các queue `-dev` trên SQS Console (mục *Chạy local → 1*) và IAM user `tickethub-dev` (mục *Chạy local → 2*) nếu muốn chạy bằng mvnw với SQS thật.
- [ ] Copy `tickethub-service/.mvn` sang 3 folder service mới.
- [ ] Triển khai lên AWS theo `docs/aws-tach-service.md`.

### Môi trường dev

- [ ] Sửa IntelliJ không nạp được thư viện (code vẫn build được bằng Maven):
  - Settings → Build Tools → Maven → *Maven home path* = **Bundled (Maven 3)**; *Importing → JDK for importer* = 21; Reload.
  - Nếu chưa được: đóng IntelliJ, xoá `.idea`, mở lại folder `tickethub-service`.
  - Kiểm tra phiên bản IntelliJ (Spring Boot 4 cần bản mới, khoảng 2025.2 trở lên).
- [ ] `git init -b main`, commit lần đầu, push lên GitHub.

### Phía frontend (`tickethub-fe`)

- [ ] Đặt `USE_MOCK = false` trong `src/api.ts` khi chạy với BE thật.
- [ ] Đổi kiểu `id` của sự kiện sang số (BE trả `id: 1`, mock đang dùng `"flash-sale"`), và sửa badge Flash sale đang so cứng `event.id === "flash-sale"`.
- [ ] Mock mode: xử lý mọi đơn `PENDING` mỗi khi mock nhận request, để kịch bản bắn đơn đồng loạt ở trang Demo có trừ vé.
- [ ] Footer: đọc header `X-Instance-Id` / `X-Az` từ response gần nhất thay vì chỉ gọi `whoami` một lần lúc tải trang.
- [ ] Thêm `timestamp` vào kiểu `Instance` của `whoami`.
- [ ] Mục "Mô phỏng người mua khác": cập nhật số vé còn lại mỗi 1 giây (hiện là 2 giây).
- [ ] Thay `public/favicon.svg` mặc định của Figma Make.

### Tạm hoãn (làm sau nếu cần cho báo cáo)

- [ ] Test tích hợp với Testcontainers (Postgres + SQS): bắn 50 đơn đồng thời vào sự kiện 5 vé, kỳ vọng 5 `CONFIRMED`, 45 `FAILED`, `remaining = 0`; thêm test validate và test message trùng.
- [ ] Chế độ xử lý đồng bộ `app.order-mode: async|sync` để so sánh "đồng bộ vs qua SQS".
- [ ] Tham số `GET /api/whoami?delayMs=…` giả lập endpoint chậm, cho thí nghiệm Round Robin vs Least Outstanding Requests.
