package com.portfolio.employeeservice;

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

@EnableAsync
@EnableScheduling
@Import({SagaOutbox.class, OutboxJournal.class, ProcessedEvents.class, SagaConsumerConfiguration.class})
@SpringBootApplication
@EnableDiscoveryClient
public class EmployeeServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EmployeeServiceApplication.class, args);
    }

}
