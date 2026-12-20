package com.portfolio.sagamessaging.journal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
public class SagaConsumerConfiguration {
    @Bean
    public DefaultErrorHandler sagaConsumerErrorHandler() {
        // The default recoverer logs the record at ERROR when retries are exhausted.
        return new DefaultErrorHandler(new FixedBackOff(1000L, 2L));
    }
}
