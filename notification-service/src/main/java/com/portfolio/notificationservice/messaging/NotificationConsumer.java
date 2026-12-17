package com.portfolio.notificationservice.messaging;

import com.portfolio.notificationservice.dto.NotificationEmailDto;
import com.portfolio.notificationservice.messaging.event.NotificationEmailRequestedEvent;
import com.portfolio.notificationservice.service.NotificationService;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationConsumer {

    private final NotificationService notificationService;
    private final Validator validator;

    @KafkaListener(topics = "${app.kafka.topic.notification}")
    public void recevoir(
            @Payload NotificationEmailRequestedEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {

        log.info("[Kafka] Message reçu : eventId={} leaveId={} partition={} offset={}",
                event.eventId(), event.leaveId(), partition, offset);

        // Conversion vers le DTO existant, qui porte les contraintes (@NotBlank, @Email)
        NotificationEmailDto dto = new NotificationEmailDto(
                event.email(), event.sujet(), event.contenu());

        var violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(
                    "Événement invalide eventId=" + event.eventId(), violations);
        }

        notificationService.envoyerEmail(dto);
        log.info("[Kafka] E-mail envoyé : eventId={} destinataire={}",
                event.eventId(), event.email());
    }
}