package com.portfolio.notificationservice;

import com.portfolio.sagamessaging.journal.ProcessedEvents;
import com.portfolio.sagamessaging.journal.SagaConsumerConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@Import({ProcessedEvents.class, SagaConsumerConfiguration.class})
@SpringBootApplication
@EnableDiscoveryClient
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }

}
