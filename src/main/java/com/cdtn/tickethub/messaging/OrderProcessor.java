package com.cdtn.tickethub.messaging;

import java.util.UUID;

import com.cdtn.tickethub.event.EventRepository;
import com.cdtn.tickethub.infra.InstanceInfo;
import com.cdtn.tickethub.order.OrderStatus;
import com.cdtn.tickethub.order.TicketOrder;
import com.cdtn.tickethub.order.TicketOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consumer: xử lý một đơn trong một transaction. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderProcessor {

    private final TicketOrderRepository orders;
    private final EventRepository events;
    private final InstanceInfo instance;

    @Transactional
    public void process(UUID orderId) {
        // 1. Khoá dòng đơn hàng. SQS có thể giao trùng message; nhờ khoá,
        //    consumer thứ hai phải chờ và sẽ thấy đơn không còn PENDING.
        TicketOrder order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy đơn " + orderId));

        if (order.getStatus() != OrderStatus.PENDING) {
            log.info("Bỏ qua đơn {}: đã {}", orderId, order.getStatus());
            return;
        }

        // 2. Trừ vé có điều kiện: chỉ thành công khi còn đủ vé. Queue FIFO đã cho các đơn
        //    cùng sự kiện chạy lần lượt; điều kiện remaining >= qty vẫn giữ làm lớp an toàn.
        int updated = events.decrementRemaining(order.getEventId(), order.getQuantity());

        // 3. Ghi kết quả. Commit cùng lúc với việc trừ vé.
        if (updated == 1) {
            // Dòng events đang bị khoá bởi câu UPDATE trên nên đợt bán đọc được là chính xác.
            order.confirm(instance, events.findSaleRound(order.getEventId()));
        } else {
            order.fail(instance);
        }
        log.info("Đơn {} -> {} (event {}, qty {})", orderId, order.getStatus(), order.getEventId(),
                order.getQuantity());
    }
}
