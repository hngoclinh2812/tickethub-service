package com.cdtn.tickethub.event;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Event {

    /** Số vé mặc định của mỗi sự kiện, cũng là số vé sau khi reset. */
    public static final int DEFAULT_TICKETS = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "event_date", nullable = false)
    private Instant date;

    @Column(nullable = false)
    private String venue;

    @Column(nullable = false)
    private Long price;

    @Column(nullable = false)
    private Integer total;

    /** Chỉ thay đổi qua EventRepository.decrementRemaining (UPDATE có điều kiện). */
    @Column(nullable = false)
    private Integer remaining;

    /** Đợt bán, tăng 1 mỗi lần reset vé. Chỉ thay đổi qua EventRepository.resetAll. */
    @Column(name = "sale_round", nullable = false)
    private Integer saleRound;
}
