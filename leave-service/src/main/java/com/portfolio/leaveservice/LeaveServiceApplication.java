package com.portfolio.leaveservice;

import com.portfolio.sagamessaging.journal.ProcessedEvents;
import com.portfolio.sagamessaging.journal.SagaConsumerConfiguration;
import org.springframework.context.annotation.Import;
import com.portfolio.sagamessaging.SagaOutbox;
import com.portfolio.sagamessaging.journal.OutboxJournal;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@EnableAsync
@EnableScheduling
@Import({SagaOutbox.class, OutboxJournal.class, ProcessedEvents.class, SagaConsumerConfiguration.class})
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
public class LeaveServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(LeaveServiceApplication.class, args);
    }

}
