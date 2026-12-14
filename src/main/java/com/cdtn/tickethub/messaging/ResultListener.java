package com.cdtn.tickethub.messaging;

import com.cdtn.tickethub.messaging.Messages.OrderResult;
import com.cdtn.tickethub.order.OrderService;
import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Nhận kết quả thanh toán / hoàn tiền từ payment-service và refund-service. */
@Component
@RequiredArgsConstructor
public class ResultListener {

    private final OrderService orderService;

    @SqsListener("${app.queues.results}")
    public void onMessage(OrderResult result) {
        orderService.applyResult(result);
    }
}
