package com.cdtn.tickethub.order;

import org.springframework.security.oauth2.jwt.Jwt;

/** Người mua, đọc từ JWT do auth-service ký. */
public record Buyer(Long userId, String fullName, String email, String phone) {

    public static Buyer from(Jwt jwt) {
        return new Buyer(Long.valueOf(jwt.getSubject()), jwt.getClaimAsString("name"),
                jwt.getClaimAsString("email"), jwt.getClaimAsString("phone"));
    }
}
