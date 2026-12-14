package com.cdtn.tickethub.order;

/**
 * PENDING → CONFIRMED (đã giữ vé) | FAILED
 * CONFIRMED → PAYING → PAID (thanh toán lỗi thì quay về CONFIRMED)
 * CONFIRMED → CANCELLED (cộng lại vé)
 * PAID → REFUNDING → REFUNDED (cộng lại vé; hoàn tiền lỗi thì quay về PAID)
 */
public enum OrderStatus {
    PENDING, CONFIRMED, FAILED, PAYING, PAID, CANCELLED, REFUNDING, REFUNDED
}
