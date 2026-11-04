package com.cdtn.tickethub.infra;

import java.time.Instant;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class WhoamiController {

    private final InstanceInfo instance;

    public record WhoamiResponse(String instanceId, String az, Instant timestamp) {
    }

    @GetMapping("/api/whoami")
    public WhoamiResponse whoami() {
        return new WhoamiResponse(instance.id(), instance.az(), Instant.now());
    }
}
