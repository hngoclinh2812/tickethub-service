package com.cdtn.tickethub.messaging;

import java.util.UUID;

import com.cdtn.tickethub.messaging.Messages.MoneyRequest;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Producer: gửi message lên SQS. Chỉ gọi SAU khi transaction đổi trạng thái đơn đã commit. */
@Component
public class OrderPublisher {

    private final SqsTemplate sqs;
    private final String ordersQueue;
    private final String paymentsQueue;
    private final String refundsQueue;

    public OrderPublisher(SqsTemplate sqs,
                          @Value("${app.queues.orders}") String ordersQueue,
                          @Value("${app.queues.payments}") String paymentsQueue,
                          @Value("${app.queues.refunds}") String refundsQueue) {
        this.sqs = sqs;
        this.ordersQueue = ordersQueue;
        this.paymentsQueue = paymentsQueue;
        this.refundsQueue = refundsQueue;
    }

    /**
     * Giữ vé: message chỉ chứa id, dữ liệu đơn đọc lại từ DB.
     * Queue orders là FIFO, nhóm theo sự kiện (MessageGroupId = eventId): các đơn cùng sự kiện
     * được xử lý lần lượt theo thứ tự gửi, các sự kiện khác nhau vẫn chạy song song.
     * DeduplicationId = orderId để SQS bỏ message gửi trùng trong 5 phút.
     */
    public void publish(UUID orderId, Long eventId) {
        sqs.send(to -> to.queue(ordersQueue)
                .payload(orderId.toString())
                .messageGroupId("event-" + eventId)
                .messageDeduplicationId(orderId.toString()));
    }

    public void requestPayment(UUID orderId, long amount) {
        sqs.send(paymentsQueue, new MoneyRequest(orderId, amount));
    }

    public void requestRefund(UUID orderId, long amount) {
        sqs.send(refundsQueue, new MoneyRequest(orderId, amount));
    }
}
