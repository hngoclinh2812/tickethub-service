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

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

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

    public static TicketOrder pending(CreateOrderRequest req, InstanceInfo instance) {
        TicketOrder o = new TicketOrder();
        o.id = UUID.randomUUID();
        o.eventId = req.eventId();
        o.fullName = req.fullName().trim();
        o.email = req.email().trim();
        o.phone = req.phone().trim();
        o.quantity = req.quantity();
        o.status = OrderStatus.PENDING;
        o.createdBy = instance.id();
        o.createdAz = instance.az();
        o.createdAt = Instant.now();
        return o;
    }

    public void confirm(InstanceInfo instance) {
        finish(OrderStatus.CONFIRMED, instance);
    }

    public void fail(InstanceInfo instance) {
        finish(OrderStatus.FAILED, instance);
    }

    private void finish(OrderStatus result, InstanceInfo instance) {
        if (status != OrderStatus.PENDING) {
            throw new IllegalStateException("Đơn " + id + " đã ở trạng thái " + status);
        }
        status = result;
        processedBy = instance.id();
        processedAz = instance.az();
        processedAt = Instant.now();
    }
}
