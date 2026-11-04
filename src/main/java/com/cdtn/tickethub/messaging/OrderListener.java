package com.cdtn.tickethub.messaging;

import java.util.UUID;

import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Nhận message từ SQS. Xử lý xong không lỗi thì message được xoá khỏi queue.
 * Nếu ném exception, message hiện lại sau visibility timeout; quá maxReceiveCount
 * lần thì SQS chuyển sang DLQ.
 */
@Component
@RequiredArgsConstructor
public class OrderListener {

    private final OrderProcessor processor;

    @SqsListener("${app.queue}")
    public void onMessage(String orderId) {
        processor.process(UUID.fromString(orderId.trim()));
    }
}
