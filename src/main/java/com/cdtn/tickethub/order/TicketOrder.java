package com.cdtn.tickethub.order;

import java.time.Instant;
import java.util.UUID;

import com.cdtn.tickethub.infra.InstanceInfo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Đơn mua vé. Đặt tên TicketOrder vì "Order" là từ khoá trong SQL/JPQL. */
@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketOrder {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    /** Null với các đơn tạo trước khi có đăng nhập. */
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private Integer quantity;

    /** Tổng tiền = giá vé × số lượng, chốt lúc tạo đơn. */
    @Column(nullable = false)
    private Long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    /** Đợt bán của sự kiện lúc đơn giữ được vé; null nếu chưa giữ được vé. */
    @Column(name = "sale_round")
    private Integer saleRound;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_az", nullable = false)
    private String createdAz;

    @Column(name = "processed_by")
    private String processedBy;

    @Column(name = "processed_az")
    private String processedAz;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    /** Instance payment-service đã xử lý thanh toán. */
    @Column(name = "paid_by")
    private String paidBy;

    @Column(name = "paid_az")
    private String paidAz;

    @Column(name = "paid_at")
    private Instant paidAt;

    /** Instance refund-service đã xử lý hoàn tiền. */
    @Column(name = "refunded_by")
    private String refundedBy;

    @Column(name = "refunded_az")
    private String refundedAz;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    public static TicketOrder pending(CreateOrderRequest req, Buyer buyer, long price, InstanceInfo instance) {
        TicketOrder o = new TicketOrder();
        o.id = UUID.randomUUID();
        o.eventId = req.eventId();
        o.userId = buyer.userId();
        o.fullName = buyer.fullName();
        o.email = buyer.email();
        o.phone = buyer.phone();
        o.quantity = req.quantity();
        o.amount = price * req.quantity();
        o.status = OrderStatus.PENDING;
        o.createdBy = instance.id();
        o.createdAz = instance.az();
        o.createdAt = Instant.now();
        return o;
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId != null && this.userId.equals(userId);
    }

    // ---- Giữ vé (consumer của queue orders) ----

    public void confirm(InstanceInfo instance, Integer saleRound) {
        finishReservation(OrderStatus.CONFIRMED, instance);
        this.saleRound = saleRound;
    }

    public void fail(InstanceInfo instance) {
        finishReservation(OrderStatus.FAILED, instance);
    }

    private void finishReservation(OrderStatus result, InstanceInfo instance) {
        require(OrderStatus.PENDING);
        status = result;
        processedBy = instance.id();
        processedAz = instance.az();
        processedAt = Instant.now();
    }

    // ---- Thanh toán ----

    public void startPayment() {
        require(OrderStatus.CONFIRMED);
        status = OrderStatus.PAYING;
    }

    /** Không gửi được yêu cầu thanh toán lên SQS: trả đơn về như cũ. */
    public void undoStartPayment() {
        require(OrderStatus.PAYING);
        status = OrderStatus.CONFIRMED;
    }

    public void finishPayment(boolean success, String instanceId, String az) {
        require(OrderStatus.PAYING);
        if (success) {
            status = OrderStatus.PAID;
            paidBy = instanceId;
            paidAz = az;
            paidAt = Instant.now();
        } else {
            status = OrderStatus.CONFIRMED;
        }
    }

    // ---- Hủy đơn chưa thanh toán ----

    public void cancel() {
        require(OrderStatus.CONFIRMED);
        status = OrderStatus.CANCELLED;
        cancelledAt = Instant.now();
    }

    // ---- Trả vé đã thanh toán (hoàn tiền) ----

    public void startRefund() {
        require(OrderStatus.PAID);
        status = OrderStatus.REFUNDING;
    }

    public void undoStartRefund() {
        require(OrderStatus.REFUNDING);
        status = OrderStatus.PAID;
    }

    public void finishRefund(boolean success, String instanceId, String az) {
        require(OrderStatus.REFUNDING);
        if (success) {
            status = OrderStatus.REFUNDED;
            refundedBy = instanceId;
            refundedAz = az;
            refundedAt = Instant.now();
        } else {
            status = OrderStatus.PAID;
        }
    }

    private void require(OrderStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Đơn " + id + " đang ở trạng thái " + status + ", cần " + expected);
        }
    }
}
