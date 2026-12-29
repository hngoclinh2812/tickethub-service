-- Mặc định mỗi sự kiện có 50 vé, và hỗ trợ reset số vé (POST /api/events/reset).

-- Đợt bán: mỗi lần reset tăng 1. Đơn ghi lại đợt mà nó đã giữ vé; khi hủy / hoàn tiền,
-- chỉ cộng lại vé nếu sự kiện vẫn ở đúng đợt đó (vé của đợt cũ đã được reset tính lại rồi).
ALTER TABLE events ADD COLUMN sale_round INTEGER NOT NULL DEFAULT 1;

-- NULL: chưa giữ được vé, hoặc đơn có trước migration này (trước lần đặt lại 50 vé bên dưới).
ALTER TABLE orders ADD COLUMN sale_round INTEGER;

UPDATE events SET total = 50, remaining = 50;
