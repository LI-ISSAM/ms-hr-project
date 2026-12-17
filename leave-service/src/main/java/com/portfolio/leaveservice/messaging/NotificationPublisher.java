package com.portfolio.leaveservice.messaging;

import com.portfolio.leaveservice.messaging.event.NotificationEmailRequestedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@Slf4j
public class NotificationPublisher {

    private final KafkaTemplate<String, NotificationEmailRequestedEvent> kafkaTemplate;
    private final String topicNotification;

    public NotificationPublisher(
            KafkaTemplate<String, NotificationEmailRequestedEvent> kafkaTemplate,
            @Value("${app.kafka.topic.notification}") String topicNotification) {
        this.kafkaTemplate = kafkaTemplate;
        this.topicNotification = topicNotification;
    }

    // Appelée APRÈS le commit de la transaction locale (afterCommit)
    public void envoyer(Long leaveId, String correlationId,
                        String email, String sujet, String contenu) {

        NotificationEmailRequestedEvent event = new NotificationEmailRequestedEvent(
                UUID.randomUUID(),
                1,
                Instant.now().toString(),
                correlationId,
                leaveId,
                email,
                sujet,
                contenu);

        // Clé = id de la demande : tous les événements d'une même demande
        // (création, approbation, refus) vont dans la même partition, donc dans l'ordre
        String messageKey = leaveId.toString();

        kafkaTemplate.send(topicNotification, messageKey, event)
                .whenComplete((result, ex) -> {
                    // Si Kafka est indisponible à cet instant, l'événement est perdu :
                    // limite connue, résolue par le pattern Transactional Outbox (V8).
                    if (ex != null) {
                        log.error("[Kafka] Échec de publication : leaveId={} eventId={} : {}",
                                leaveId, event.eventId(), ex.getMessage());
                    } else {
                        log.info("[Kafka] Événement notification publié : leaveId={} partition={} offset={} eventId={}",
                                leaveId,
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset(),
                                event.eventId());
                    }
                });
    }
}