package com.cdtn.tickethub.order;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketOrderRepository extends JpaRepository<TicketOrder, UUID> {

    /**
     * SELECT ... FOR UPDATE: khoá dòng đơn hàng đến hết transaction,
     * để hai consumer nhận trùng một message không xử lý cùng lúc.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from TicketOrder o where o.id = :id")
    Optional<TicketOrder> findByIdForUpdate(@Param("id") UUID id);

    List<TicketOrder> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
}
