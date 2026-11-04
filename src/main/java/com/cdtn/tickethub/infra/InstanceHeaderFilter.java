package com.cdtn.tickethub.infra;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Gắn instance phục vụ request vào mọi response, để FE biết ALB đã chuyển request tới đâu. */
@Component
@RequiredArgsConstructor
public class InstanceHeaderFilter extends OncePerRequestFilter {

    private final InstanceInfo instance;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Instance-Id", instance.id());
        response.setHeader("X-Az", instance.az());
        chain.doFilter(request, response);
    }
}
