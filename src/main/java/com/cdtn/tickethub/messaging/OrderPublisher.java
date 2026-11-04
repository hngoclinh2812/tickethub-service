package com.cdtn.tickethub.messaging;

import java.util.UUID;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Producer: gửi orderId lên SQS. Message chỉ chứa id, dữ liệu đơn đọc lại từ DB. */
@Component
public class OrderPublisher {

    private final SqsTemplate sqs;
    private final String queue;

    public OrderPublisher(SqsTemplate sqs, @Value("${app.queue}") String queue) {
        this.sqs = sqs;
        this.queue = queue;
    }

    public void publish(UUID orderId) {
        sqs.send(queue, orderId.toString());
    }
}
