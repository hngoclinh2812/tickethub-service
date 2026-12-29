package com.cdtn.tickethub.event;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long> {

    /**
     * Trừ vé nguyên tử: chỉ trừ khi còn đủ vé.
     * Trả 1 nếu trừ được, 0 nếu không đủ vé. Không bao giờ bán vượt.
     */
    @Modifying
    @Query("update Event e set e.remaining = e.remaining - :qty where e.id = :id and e.remaining >= :qty")
    int decrementRemaining(@Param("id") Long id, @Param("qty") int qty);

    /**
     * Cộng lại vé khi hủy đơn hoặc hoàn tiền. Điều kiện remaining + qty <= total
     * (cùng với CHECK trong DB) chặn việc cộng vượt tổng số vé. Vé giữ ở đợt bán trước
     * lần reset gần nhất không được cộng lại (trả 0).
     */
    @Modifying
    @Query("update Event e set e.remaining = e.remaining + :qty "
            + "where e.id = :id and e.saleRound = :round and e.remaining + :qty <= e.total")
    int incrementRemaining(@Param("id") Long id, @Param("qty") int qty, @Param("round") Integer round);

    @Query("select e.saleRound from Event e where e.id = :id")
    Integer findSaleRound(@Param("id") Long id);

    /** Đặt lại số vé của mọi sự kiện và mở đợt bán mới. */
    @Modifying
    @Query("update Event e set e.total = :tickets, e.remaining = :tickets, e.saleRound = e.saleRound + 1")
    int resetAll(@Param("tickets") int tickets);
}
