-- Thanh toán, hủy đơn, trả vé (hoàn tiền) và gắn đơn với tài khoản.

ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check CHECK (status IN (
    'PENDING', 'CONFIRMED', 'FAILED', 'PAYING', 'PAID', 'CANCELLED', 'REFUNDING', 'REFUNDED'));

-- Đơn tạo trước khi có đăng nhập không có user_id: không ai xem/thanh toán được nữa.
ALTER TABLE orders ADD COLUMN user_id BIGINT;
CREATE INDEX idx_orders_user_id ON orders (user_id, created_at DESC);

-- Tổng tiền chốt lúc tạo đơn; tính lại cho đơn cũ từ giá sự kiện.
ALTER TABLE orders ADD COLUMN amount BIGINT;
UPDATE orders o SET amount = o.quantity * e.price FROM events e WHERE e.id = o.event_id;
ALTER TABLE orders ALTER COLUMN amount SET NOT NULL;
ALTER TABLE orders ADD CONSTRAINT orders_amount_check CHECK (amount >= 0);

-- Instance payment-service / refund-service đã xử lý, để thấy phân tải qua SQS.
ALTER TABLE orders ADD COLUMN paid_by      VARCHAR(64);
ALTER TABLE orders ADD COLUMN paid_az      VARCHAR(32);
ALTER TABLE orders ADD COLUMN paid_at      TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN refunded_by  VARCHAR(64);
ALTER TABLE orders ADD COLUMN refunded_az  VARCHAR(32);
ALTER TABLE orders ADD COLUMN refunded_at  TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN cancelled_at TIMESTAMPTZ;
