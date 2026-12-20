package com.portfolio.sagamessaging.journal;

import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaConsumerFactoryCustomizer;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
public class SagaConsumerConfiguration {
    @Bean
    public DefaultKafkaProducerFactoryCustomizer outboxSerializer() {
        // The journal already holds JSON, even when Config Server still advertises the V8.0 serializer.
        return factory -> factory.updateConfigs(Map.of(
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
    }

    @Bean
    public DefaultKafkaConsumerFactoryCustomizer sagaDeserializer() {
        return factory -> factory.updateConfigs(Map.of(
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class,
                ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, LeaveEventDeserializer.class));
    }

    @Bean
    public DefaultErrorHandler sagaConsumerErrorHandler() {
        // The default recoverer logs the record at ERROR when retries are exhausted.
        return new DefaultErrorHandler(new FixedBackOff(1000L, 2L));
    }
}
