package com.cdtn.tickethub.order;

import java.util.UUID;

import com.cdtn.tickethub.common.ServiceUnavailableException;
import com.cdtn.tickethub.infra.InstanceInfo;
import com.cdtn.tickethub.messaging.OrderPublisher;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderPublisher publisher;
    private final InstanceInfo instance;

    @PostMapping
    public ResponseEntity<OrderResponses.Created> create(@Valid @RequestBody CreateOrderRequest req) {
        // 1. Lưu đơn PENDING. Transaction đã commit khi hàm này trả về.
        TicketOrder order = orderService.createPending(req);

        // 2. Chỉ gửi message SAU khi commit, để consumer luôn tìm thấy đơn trong DB.
        try {
            publisher.publish(order.getId());
        } catch (RuntimeException ex) {
            log.error("Không gửi được đơn {} lên SQS", order.getId(), ex);
            orderService.markFailed(order.getId());
            throw new ServiceUnavailableException("Hệ thống đang bận, vui lòng thử lại", ex);
        }

        return ResponseEntity.accepted()
                .body(new OrderResponses.Created(order.getId(), instance.id(), instance.az()));
    }

    @GetMapping("/{id}")
    public OrderResponses.Detail get(@PathVariable UUID id) {
        return orderService.get(id);
    }
}
