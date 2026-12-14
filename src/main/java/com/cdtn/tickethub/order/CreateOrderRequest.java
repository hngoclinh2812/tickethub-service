package com.cdtn.tickethub.order;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Họ tên, email, SĐT lấy từ JWT của người đăng nhập, không nhận từ body. */
public record CreateOrderRequest(
        @NotNull Long eventId,
        @NotNull @Min(1) @Max(4) Integer quantity) {
}
