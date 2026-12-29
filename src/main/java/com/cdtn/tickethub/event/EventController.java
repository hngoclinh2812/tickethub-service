package com.cdtn.tickethub.event;

import java.util.List;

import com.cdtn.tickethub.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventController {

    private final EventRepository events;

    @GetMapping
    public List<EventResponse> list() {
        return events.findAll(Sort.by("date")).stream().map(EventResponse::from).toList();
    }

    @GetMapping("/{id}")
    public EventResponse get(@PathVariable Long id) {
        return events.findById(id)
                .map(EventResponse::from)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sự kiện " + id));
    }

    /** Đặt lại mọi sự kiện về số vé mặc định. Không đụng tới các đơn đã có. */
    @PostMapping("/reset")
    @Transactional
    public List<EventResponse> reset() {
        int count = events.resetAll(Event.DEFAULT_TICKETS);
        log.info("Reset {} sự kiện về {} vé", count, Event.DEFAULT_TICKETS);
        return list();
    }
}
