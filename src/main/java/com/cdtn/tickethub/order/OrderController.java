package com.cdtn.tickethub.order;

import java.util.List;
import java.util.UUID;

import com.cdtn.tickethub.common.ServiceUnavailableException;
import com.cdtn.tickethub.infra.InstanceInfo;
import com.cdtn.tickethub.messaging.OrderPublisher;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Mọi endpoint ở đây cần JWT (xem SecurityConfig). */
@Slf4j
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderPublisher publisher;
    private final InstanceInfo instance;

    @PostMapping
    public ResponseEntity<OrderResponses.Created> create(@Valid @RequestBody CreateOrderRequest req,
                                                         @AuthenticationPrincipal Jwt jwt) {
        // 1. Lưu đơn PENDING. Transaction đã commit khi hàm này trả về.
        TicketOrder order = orderService.createPending(req, Buyer.from(jwt));

        // 2. Chỉ gửi message SAU khi commit, để consumer luôn tìm thấy đơn trong DB.
        try {
            publisher.publish(order.getId(), order.getEventId());
        } catch (RuntimeException ex) {
            log.error("Không gửi được đơn {} lên SQS", order.getId(), ex);
            orderService.markFailed(order.getId());
            throw new ServiceUnavailableException("Hệ thống đang bận, vui lòng thử lại", ex);
        }

        return ResponseEntity.accepted()
                .body(new OrderResponses.Created(order.getId(), instance.id(), instance.az()));
    }

    /** Đơn của người đang đăng nhập, mới nhất trước. */
    @GetMapping
    public List<OrderResponses.Detail> listMine(@AuthenticationPrincipal Jwt jwt) {
        return orderService.listMine(userId(jwt));
    }

    @GetMapping("/{id}")
    public OrderResponses.Detail get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return orderService.get(id, userId(jwt));
    }

    /** CONFIRMED → PAYING, gửi yêu cầu sang payment-service. FE polling tới PAID. */
    @PostMapping("/{id}/pay")
    public ResponseEntity<OrderResponses.Detail> pay(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        Long userId = userId(jwt);
        TicketOrder order = orderService.startPayment(id, userId);
        try {
            publisher.requestPayment(order.getId(), order.getAmount());
        } catch (RuntimeException ex) {
            log.error("Không gửi được yêu cầu thanh toán đơn {} lên SQS", id, ex);
            orderService.undoStartPayment(id);
            throw new ServiceUnavailableException("Hệ thống đang bận, vui lòng thử lại", ex);
        }
        return ResponseEntity.accepted().body(orderService.get(id, userId));
    }

    /**
     * Đơn CONFIRMED: hủy ngay, cộng lại vé, trả 200.
     * Đơn PAID: chuyển REFUNDING, gửi yêu cầu sang refund-service, trả 202; FE polling tới REFUNDED.
     */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<OrderResponses.Detail> cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        Long userId = userId(jwt);
        TicketOrder order = orderService.cancel(id, userId);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return ResponseEntity.ok(orderService.get(id, userId));
        }
        try {
            publisher.requestRefund(order.getId(), order.getAmount());
        } catch (RuntimeException ex) {
            log.error("Không gửi được yêu cầu hoàn tiền đơn {} lên SQS", id, ex);
            orderService.undoStartRefund(id);
            throw new ServiceUnavailableException("Hệ thống đang bận, vui lòng thử lại", ex);
        }
        return ResponseEntity.accepted().body(orderService.get(id, userId));
    }

    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
