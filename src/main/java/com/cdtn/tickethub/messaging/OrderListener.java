package com.cdtn.tickethub.messaging;

import java.util.UUID;

import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Nhận message giữ vé từ SQS FIFO. Spring Cloud AWS nhận ra queue FIFO qua đuôi .fifo và xử lý
 * các message cùng nhóm (cùng sự kiện) lần lượt từng cái, nhóm khác nhau song song.
 * Xử lý xong không lỗi thì message được xoá khỏi queue.
 * Nếu ném exception, message hiện lại sau visibility timeout; quá maxReceiveCount
 * lần thì SQS chuyển sang DLQ.
 */
@Component
@RequiredArgsConstructor
public class OrderListener {

    private final OrderProcessor processor;

    @SqsListener("${app.queues.orders}")
    public void onMessage(String orderId) {
        processor.process(UUID.fromString(orderId.trim()));
    }
}
