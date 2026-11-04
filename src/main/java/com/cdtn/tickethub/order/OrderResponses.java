package com.cdtn.tickethub.order;

import java.util.UUID;

public final class OrderResponses {

    private OrderResponses() {
    }

    /** Trả ngay sau POST /api/orders (202): instance là nơi NHẬN đơn. */
    public record Created(UUID orderId, String instanceId, String az) {
    }

    /**
     * GET /api/orders/{id}: instance là nơi XỬ LÝ đơn (consumer),
     * hoặc nơi nhận đơn nếu đơn còn PENDING.
     */
    public record Detail(UUID orderId, OrderStatus status, Long eventId, Integer quantity, String instanceId,
                         String az) {

        static Detail from(TicketOrder o) {
            boolean processed = o.getProcessedBy() != null;
            return new Detail(o.getId(), o.getStatus(), o.getEventId(), o.getQuantity(),
                    processed ? o.getProcessedBy() : o.getCreatedBy(),
                    processed ? o.getProcessedAz() : o.getCreatedAz());
        }
    }
}
