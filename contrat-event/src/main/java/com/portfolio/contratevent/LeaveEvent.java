package com.portfolio.contratevent;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeaveEvent(UUID eventId, int eventVersion, Instant occurredAt,
                         String correlationId, UUID causationId, Snapshot leave, String reason) {
    public record Snapshot(long id, long employeeId, LocalDate startDate, LocalDate endDate,
                           String type, String email) {
        public Snapshot withEmail(String address) {
            return new Snapshot(id, employeeId, startDate, endDate, type, address);
        }
    }

    public static LeaveEvent create(String key, UUID cause, Snapshot leave, String reason) {
        return new LeaveEvent(UUID.randomUUID(), 1, Instant.now(), key, cause, leave, reason);
    }

    public LeaveEvent next(Snapshot snapshot, String reason) {
        return create(correlationId, eventId, snapshot, reason);
    }
}
