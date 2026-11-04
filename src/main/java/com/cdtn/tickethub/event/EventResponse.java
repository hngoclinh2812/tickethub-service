package com.cdtn.tickethub.event;

import java.time.Instant;

public record EventResponse(Long id, String name, Instant date, String venue, Long price, Integer total,
                            Integer remaining) {

    public static EventResponse from(Event e) {
        return new EventResponse(e.getId(), e.getName(), e.getDate(), e.getVenue(), e.getPrice(), e.getTotal(),
                e.getRemaining());
    }
}
