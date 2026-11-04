package com.cdtn.tickethub.event;

import java.util.List;

import com.cdtn.tickethub.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
