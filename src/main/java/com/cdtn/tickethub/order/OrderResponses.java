package com.cdtn.tickethub.order;

import java.time.Instant;
import java.util.UUID;

public final class OrderResponses {

    private OrderResponses() {
    }

    /** Trả ngay sau POST /api/orders (202): instance là nơi NHẬN đơn. */
    public record Created(UUID orderId, String instanceId, String az) {
    }

    /**
     * GET /api/orders/{id}: instanceId/az là nơi XỬ LÝ giữ vé (consumer),
     * hoặc nơi nhận đơn nếu đơn còn PENDING. paidBy/refundedBy là instance
     * payment-service / refund-service đã xử lý.
     */
    public record Detail(UUID orderId, OrderStatus status, Long eventId, Integer quantity, Long amount,
                         Instant createdAt, String instanceId, String az, String paidBy, String paidAz,
                         String refundedBy, String refundedAz) {

        static Detail from(TicketOrder o) {
            boolean processed = o.getProcessedBy() != null;
            return new Detail(o.getId(), o.getStatus(), o.getEventId(), o.getQuantity(), o.getAmount(),
                    o.getCreatedAt(),
                    processed ? o.getProcessedBy() : o.getCreatedBy(),
                    processed ? o.getProcessedAz() : o.getCreatedAz(),
                    o.getPaidBy(), o.getPaidAz(), o.getRefundedBy(), o.getRefundedAz());
        }
    }
}
