package com.portfolio.sagamessaging.journal;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class ProcessedEvents {
    private static final Logger log = LoggerFactory.getLogger(ProcessedEvents.class);
    private final JdbcTemplate db;

    public ProcessedEvents(JdbcTemplate db) {
        this.db = db;
        db.execute("""
            create table if not exists processed_event (
                event_id uuid primary key, traite_le timestamptz not null default current_timestamp)
            """);
        db.execute("""
            do $$ begin
                if to_regclass('saga_inbox') is not null then
                    insert into processed_event(event_id) select event_id from saga_inbox on conflict do nothing;
                    alter table saga_inbox rename to saga_inbox_v80;
                end if;
            end $$
            """);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstDelivery(UUID eventId) {
        boolean first = db.update("insert into processed_event(event_id) values (?) on conflict do nothing", eventId) == 1;
        if (!first) log.info("Rejeu ignoré : eventId={}", eventId);
        return first;
    }
}
