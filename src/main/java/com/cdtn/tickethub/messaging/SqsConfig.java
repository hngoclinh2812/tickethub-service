package com.cdtn.tickethub.messaging;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;

@Configuration
public class SqsConfig {

    /**
     * Không gửi header kiểu Java (JavaType) kèm message: bên nhận là service khác,
     * không có class này. Bên nhận tự đọc JSON theo kiểu tham số của @SqsListener.
     */
    @Bean
    public SqsTemplate sqsTemplate(SqsAsyncClient client) {
        return SqsTemplate.builder()
                .sqsAsyncClient(client)
                .configureDefaultConverter(c -> c.doNotSendPayloadTypeHeader())
                .build();
    }
}
