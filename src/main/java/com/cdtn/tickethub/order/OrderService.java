package com.cdtn.tickethub.order;

import java.util.UUID;

import com.cdtn.tickethub.common.NotFoundException;
import com.cdtn.tickethub.event.EventRepository;
import com.cdtn.tickethub.infra.InstanceInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final TicketOrderRepository orders;
    private final EventRepository events;
    private final InstanceInfo instance;

    @Transactional
    public TicketOrder createPending(CreateOrderRequest req) {
        if (!events.existsById(req.eventId())) {
            throw new NotFoundException("Không tìm thấy sự kiện " + req.eventId());
        }
        return orders.save(TicketOrder.pending(req, instance));
    }

    /** Dùng khi không gửi được message: tránh để đơn kẹt ở PENDING mãi. */
    @Transactional
    public void markFailed(UUID id) {
        orders.findByIdForUpdate(id)
                .filter(o -> o.getStatus() == OrderStatus.PENDING)
                .ifPresent(o -> o.fail(instance));
    }

    @Transactional(readOnly = true)
    public OrderResponses.Detail get(UUID id) {
        return orders.findById(id)
                .map(OrderResponses.Detail::from)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy đơn " + id));
    }
}
