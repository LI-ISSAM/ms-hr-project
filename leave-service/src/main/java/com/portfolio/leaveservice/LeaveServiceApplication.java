package com.portfolio.leaveservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@org.springframework.scheduling.annotation.EnableScheduling
@org.springframework.context.annotation.Import(com.portfolio.sagamessaging.SagaOutbox.class)
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
public class LeaveServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(LeaveServiceApplication.class, args);
    }

}
