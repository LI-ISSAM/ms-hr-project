package com.portfolio.notificationservice.messaging.event;   // notificationservice côté consommateur

import java.util.UUID;

public record NotificationEmailRequestedEvent(
        /** Identifiant unique de l'événement, généré par le producteur. */
        UUID eventId,
        /** Version du contrat. Initialement 1. */
        int eventVersion,
        /** Horodatage UTC de création (ISO-8601). */
        String occurredAt,
        /** Corrélation : Idempotency-Key de la demande de congé. */
        String correlationId,
        Long leaveId,
        String email,
        String sujet,
        String contenu) {
}