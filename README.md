# TicketHub – Backend

Backend bán vé TicketHub cho chuyên đề tốt nghiệp về load balancing trên AWS. Một ứng dụng Spring Boot đóng cả hai vai:

- **Producer:** nhận `POST /api/orders`, lưu đơn `PENDING`, gửi `orderId` lên SQS, trả `202` ngay.
- **Consumer:** `@SqsListener` nhận message, trừ vé trong DB, đổi đơn thành `CONFIRMED` hoặc `FAILED`.

Mọi instance sau ALB đều chạy cả hai vai, nên đơn có thể được nhận ở instance này và xử lý ở instance khác.

## Tech stack

Java 21 · Spring Boot 4 · Spring Data JPA · Flyway · PostgreSQL · Spring Cloud AWS (SQS)

## API

| Method | Path | Mô tả |
|---|---|---|
| GET | `/api/events` | Danh sách sự kiện |
| GET | `/api/events/{id}` | Một sự kiện (số vé còn lại) |
| POST | `/api/orders` | Tạo đơn → `202 {orderId, instanceId, az}` |
| GET | `/api/orders/{id}` | `{orderId, status, eventId, quantity, instanceId, az}` |
| GET | `/api/whoami` | `{instanceId, az, timestamp}` |
| GET | `/actuator/health` | Health check cho ALB |

Mọi response có header `X-Instance-Id` và `X-Az`. Lỗi trả về dạng `ProblemDetail` (RFC 9457).

Body của `POST /api/orders`:

```json
{ "eventId": 1, "fullName": "Nguyễn Văn A", "email": "a@example.com", "phone": "0901234567", "quantity": 2 }
```

`quantity` từ 1 đến 4.

## Chống bán vượt vé

1. Consumer khoá dòng đơn hàng (`SELECT … FOR UPDATE`). Nếu SQS giao trùng message, consumer thứ hai phải chờ, rồi thấy đơn không còn `PENDING` và bỏ qua.
2. Trừ vé bằng một câu `UPDATE events SET remaining = remaining - :qty WHERE id = :id AND remaining >= :qty`. Chỉ thành công khi còn đủ vé.
3. Bảng `events` có `CHECK (remaining >= 0)` làm chốt chặn cuối.
4. Message chỉ được gửi **sau khi** đơn đã commit, nên consumer luôn tìm thấy đơn. Gửi lỗi thì đơn chuyển `FAILED` và API trả `503`.
5. Xử lý lỗi ngoài ý muốn → exception → SQS giao lại sau visibility timeout; quá 3 lần thì message vào DLQ.

## Chạy local

Postgres chạy trong Docker, còn SQS dùng **queue thật trên AWS** riêng cho dev (`orders-dev`). Không dùng chung queue `orders` với môi trường AWS: consumer trên laptop sẽ lấy mất message của đơn tạo trên AWS.

### 1. Tạo queue dev trên AWS (một lần)

Vào **SQS Console**, chọn region `ap-southeast-1` (Singapore):

1. **Create queue** → Standard → tên `orders-dev-dlq` → giữ mặc định → Create.
2. **Create queue** → Standard → tên `orders-dev`:
   - Visibility timeout: `30 seconds`
   - Dead-letter queue: **Enabled**, chọn `orders-dev-dlq`, Maximum receives `3`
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
    "Resource": "arn:aws:sqs:ap-southeast-1:<ACCOUNT_ID>:orders-dev"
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

### 3. Chạy Postgres và app

```bash
docker compose up -d                 # Postgres 17 ở localhost:5432
./mvnw spring-boot:run               # Windows: .\mvnw.cmd spring-boot:run
```

App chạy ở http://localhost:8080 với profile `local` (mặc định). Flyway tự tạo bảng và seed 6 sự kiện khi khởi động lần đầu.

Thử nhanh:

```bash
curl http://localhost:8080/api/whoami
curl http://localhost:8080/api/events
```

### Chạy 2 instance trên một máy

Để thấy đơn được nhận ở một instance và xử lý ở instance khác:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --app.instance-id=local-2"
```

Hai instance cùng lắng nghe `orders-dev`, nên message được chia cho cả hai.

### Chạy FE cùng BE

Trong repo `tickethub-fe`, đặt `USE_MOCK = false` trong `src/api.ts` rồi `pnpm dev`. Vite proxy `/api` về `localhost:8080`.

## Cấu hình

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | `local` hoặc `aws` |
| `AWS_REGION` | `ap-southeast-1` | Region của SQS |
| `APP_QUEUE` | `orders-dev` (local), `orders` (aws) | Tên queue |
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
├── order/       # đơn hàng: entity, validate, API tạo/xem đơn
└── messaging/   # SQS: OrderPublisher (producer), OrderListener + OrderProcessor (consumer)
src/main/resources/
├── application.yml, application-local.yml, application-aws.yml
└── db/migration/   # V1 tạo bảng, V2 seed sự kiện
```

## Việc còn lại

### Chạy thử lần đầu

- [ ] Tạo queue `orders-dev` và `orders-dev-dlq` trên SQS Console (mục *Chạy local → 1*).
- [ ] Tạo IAM user `tickethub-dev` với policy ở mục *Chạy local → 2*, rồi chạy `aws configure`.
- [ ] `docker compose up -d` rồi `.\mvnw.cmd spring-boot:run`, mở `http://localhost:8080/api/events` thấy 6 sự kiện.
- [ ] Kiểm tra 2 điểm chỉ lộ ra khi khởi động:
  - Spring Cloud AWS `4.1.1` có tương thích với Spring Boot `4.0.9` không (lỗi thường xuất hiện ngay khi app khởi động, liên quan tới `SqsTemplate` hoặc `@SqsListener`).
  - Thuộc tính `spring.cloud.aws.sqs.queue-not-found-strategy: fail` có đúng tên không. Nếu sai, Spring bỏ qua; khi đó app có thể **tự tạo** queue thiếu DLQ nếu gõ sai tên queue.
- [ ] Tạo một đơn bằng `POST /api/orders`, xác nhận trạng thái chuyển `PENDING` → `CONFIRMED`.
- [ ] Bắn nhiều đơn vào sự kiện Flash Sale (5 vé), xác nhận chỉ đúng 5 vé được bán và `remaining` không âm.
- [ ] Chạy thêm instance thứ hai (mục *Chạy 2 instance trên một máy*), xác nhận đơn được nhận và xử lý ở các instance khác nhau.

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
