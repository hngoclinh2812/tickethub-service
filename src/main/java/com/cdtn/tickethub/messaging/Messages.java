package com.cdtn.tickethub.messaging;

import java.util.UUID;

/**
 * Nội dung message JSON trao đổi với payment-service và refund-service.
 * Các service kia khai báo record cùng cấu trúc; không dùng chung thư viện.
 */
public final class Messages {

    private Messages() {
    }

    /** Gửi vào queue payments hoặc refunds. */
    public record MoneyRequest(UUID orderId, long amount) {
    }

    public enum ResultType {
        PAYMENT, REFUND
    }

    /** Payment/refund-service gửi về queue order-results. */
    public record OrderResult(UUID orderId, ResultType type, boolean success, String instanceId, String az) {
    }
}
