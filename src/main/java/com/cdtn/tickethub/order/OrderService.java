package com.cdtn.tickethub.order;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.cdtn.tickethub.common.ConflictException;
import com.cdtn.tickethub.common.NotFoundException;
import com.cdtn.tickethub.event.Event;
import com.cdtn.tickethub.event.EventRepository;
import com.cdtn.tickethub.infra.InstanceInfo;
import com.cdtn.tickethub.messaging.Messages.OrderResult;
import com.cdtn.tickethub.messaging.Messages.ResultType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mọi thay đổi trạng thái đơn đều khoá dòng đơn (SELECT ... FOR UPDATE) trong một transaction.
 * Các hàm start* chỉ đổi trạng thái; việc gửi SQS do controller làm sau khi transaction commit.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final TicketOrderRepository orders;
    private final EventRepository events;
    private final InstanceInfo instance;

    @Transactional
    public TicketOrder createPending(CreateOrderRequest req, Buyer buyer) {
        Event event = events.findById(req.eventId())
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sự kiện " + req.eventId()));
        return orders.save(TicketOrder.pending(req, buyer, event.getPrice(), instance));
    }

    /** Dùng khi không gửi được message: tránh để đơn kẹt ở PENDING mãi. */
    @Transactional
    public void markFailed(UUID id) {
        orders.findByIdForUpdate(id)
                .filter(o -> o.getStatus() == OrderStatus.PENDING)
                .ifPresent(o -> o.fail(instance));
    }

    @Transactional(readOnly = true)
    public OrderResponses.Detail get(UUID id, Long userId) {
        return OrderResponses.Detail.from(findOwned(orders.findById(id).orElse(null), id, userId));
    }

    @Transactional(readOnly = true)
    public List<OrderResponses.Detail> listMine(Long userId) {
        return orders.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderResponses.Detail::from)
                .toList();
    }

    // ---- Thanh toán ----

    /** CONFIRMED → PAYING. Trả về đơn sau khi commit để controller gửi yêu cầu thanh toán. */
    @Transactional
    public TicketOrder startPayment(UUID id, Long userId) {
        TicketOrder order = lockOwned(id, userId);
        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw new ConflictException("Không thể thanh toán đơn đang ở trạng thái " + order.getStatus());
        }
        order.startPayment();
        return order;
    }

    @Transactional
    public void undoStartPayment(UUID id) {
        orders.findByIdForUpdate(id)
                .filter(o -> o.getStatus() == OrderStatus.PAYING)
                .ifPresent(TicketOrder::undoStartPayment);
    }

    // ---- Hủy đơn / trả vé ----

    /**
     * CONFIRMED → CANCELLED và cộng lại vé ngay.
     * PAID → REFUNDING; controller thấy trạng thái này thì gửi yêu cầu hoàn tiền.
     */
    @Transactional
    public TicketOrder cancel(UUID id, Long userId) {
        TicketOrder order = lockOwned(id, userId);
        switch (order.getStatus()) {
            case CONFIRMED -> {
                order.cancel();
                returnTickets(order);
                log.info("Đơn {} -> CANCELLED ({} vé)", id, order.getQuantity());
            }
            case PAID -> order.startRefund();
            default -> throw new ConflictException("Không thể hủy đơn đang ở trạng thái " + order.getStatus());
        }
        return order;
    }

    @Transactional
    public void undoStartRefund(UUID id) {
        orders.findByIdForUpdate(id)
                .filter(o -> o.getStatus() == OrderStatus.REFUNDING)
                .ifPresent(TicketOrder::undoStartRefund);
    }

    // ---- Kết quả từ payment-service / refund-service ----

    /**
     * Áp dụng kết quả. SQS có thể giao trùng: chỉ áp dụng khi đơn còn đúng PAYING/REFUNDING,
     * message trùng đến sau sẽ thấy trạng thái đã đổi và bị bỏ qua.
     */
    @Transactional
    public void applyResult(OrderResult result) {
        TicketOrder order = orders.findByIdForUpdate(result.orderId()).orElse(null);
        if (order == null) {
            log.warn("Bỏ qua kết quả {}: không tìm thấy đơn {}", result.type(), result.orderId());
            return;
        }
        OrderStatus expected = result.type() == ResultType.PAYMENT ? OrderStatus.PAYING : OrderStatus.REFUNDING;
        if (order.getStatus() != expected) {
            log.info("Bỏ qua kết quả {} của đơn {}: đơn đang {}", result.type(), order.getId(), order.getStatus());
            return;
        }
        if (result.type() == ResultType.PAYMENT) {
            order.finishPayment(result.success(), result.instanceId(), result.az());
        } else {
            order.finishRefund(result.success(), result.instanceId(), result.az());
            if (result.success()) {
                returnTickets(order);
            }
        }
        log.info("Đơn {} -> {} (kết quả {} từ {})", order.getId(), order.getStatus(), result.type(),
                result.instanceId());
    }

    private void returnTickets(TicketOrder order) {
        if (events.incrementRemaining(order.getEventId(), order.getQuantity(), order.getSaleRound()) != 1) {
            if (!Objects.equals(order.getSaleRound(), events.findSaleRound(order.getEventId()))) {
                log.info("Đơn {} giữ vé trước lần reset gần nhất: không cộng lại vé", order.getId());
                return;
            }
            // Chỉ xảy ra nếu dữ liệu sai lệch (cộng vượt tổng vé). Rollback để không mất dấu.
            throw new IllegalStateException("Không cộng lại được vé cho đơn " + order.getId());
        }
    }

    private TicketOrder lockOwned(UUID id, Long userId) {
        return findOwned(orders.findByIdForUpdate(id).orElse(null), id, userId);
    }

    /** Đơn của người khác trả 404 như không tồn tại, để không lộ id đơn. */
    private static TicketOrder findOwned(TicketOrder order, UUID id, Long userId) {
        if (order == null || !order.isOwnedBy(userId)) {
            throw new NotFoundException("Không tìm thấy đơn " + id);
        }
        return order;
    }
}
