package com.portfolio.sagamessaging;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.sagamessaging.journal.OutboxJournal;
import com.portfolio.sagamessaging.journal.OutboxJournal.Entry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

public class SagaOutbox {
    private static final Logger log = LoggerFactory.getLogger(SagaOutbox.class);
    private final OutboxJournal journal;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private final long minAgeMs;

    public SagaOutbox(OutboxJournal journal, KafkaTemplate<String, String> kafka, ObjectMapper json,
                      ApplicationEventPublisher events, @Value("${saga.outbox.min-age-ms:30000}") long minAgeMs) {
        if (minAgeMs <= 0) throw new IllegalArgumentException("saga.outbox.min-age-ms must be positive");
        this.journal = journal;
        this.kafka = kafka;
        this.json = json;
        this.events = events;
        this.minAgeMs = minAgeMs;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String topic, LeaveEvent event) {
        Entry entry = new Entry(event.eventId(), Long.toString(event.leave().id()), topic, json.writeValueAsString(event));
        journal.append(entry);
        events.publishEvent(entry);
    }

    @Async
    @TransactionalEventListener
    public void afterCommit(Entry entry) {
        send(entry);
    }

    @Scheduled(fixedDelayString = "${saga.outbox.delay-ms:15000}")
    public void retryPending() {
        journal.claimOlderThan(minAgeMs, minAgeMs).forEach(this::send);
    }

    private void send(Entry entry) {
        try {
            kafka.send(entry.topic(), entry.key(), entry.payload()).whenComplete((result, error) -> {
                if (error != null) {
                    log.warn("Publication en attente : eventId={}", entry.eventId(), error);
                    return;
                }
                try {
                    journal.acknowledge(entry.eventId());
                } catch (RuntimeException ex) {
                    log.error("Acquittement à reprendre : eventId={}", entry.eventId(), ex);
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Broker indisponible : eventId={}", entry.eventId(), ex);
        }
    }
}
