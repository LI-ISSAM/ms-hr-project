package com.portfolio.sagamessaging.journal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class OutboxJournal {
    public record Entry(UUID eventId, String key, String topic, String payload) {}

    private final JdbcTemplate db;

    public OutboxJournal(JdbcTemplate db) {
        this.db = db;
        db.execute("""
            create table if not exists outbox_event (
                id bigserial primary key, event_id uuid not null unique, cle_partition varchar(255) not null,
                topic varchar(255) not null, payload text not null, statut integer not null default 0 check (statut in (0,1)),
                cree_le timestamptz not null default clock_timestamp(), envoye_le timestamptz,
                prochain_essai timestamptz)
            """);
        db.execute("create index if not exists outbox_pending on outbox_event(cree_le,id) where statut=0");
        db.execute("""
            do $$ begin
                if to_regclass('saga_outbox') is not null then
                    insert into outbox_event(event_id,cle_partition,topic,payload)
                    select (payload::jsonb->>'eventId')::uuid,payload::jsonb->'leave'->>'id',topic,payload
                    from saga_outbox order by seq;
                    alter table saga_outbox rename to saga_outbox_v80;
                end if;
            end $$
            """);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(Entry entry) {
        db.update("insert into outbox_event(event_id,cle_partition,topic,payload) values (?,?,?,?)",
                entry.eventId(), entry.key(), entry.topic(), entry.payload());
    }

    @Transactional
    public List<Entry> claimOlderThan(long minAgeMs, long leaseMs) {
        // A bounded lease lets another instance retry if the relay crashes before receiving the ack.
        return db.query("""
            update outbox_event o set prochain_essai = clock_timestamp() + ? * interval '1 millisecond'
            from (select id from outbox_event where statut=0
                  and cree_le < clock_timestamp() - ? * interval '1 millisecond'
                  and (prochain_essai is null or prochain_essai <= clock_timestamp())
                  order by prochain_essai nulls first, id limit 50 for update skip locked) pending
            where o.id=pending.id returning o.event_id,o.cle_partition,o.topic,o.payload
            """, OutboxJournal::read, leaseMs, minAgeMs);
    }

    private static Entry read(ResultSet rs, int index) throws SQLException {
        return new Entry(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void acknowledge(UUID eventId) {
        db.update("update outbox_event set statut=1,envoye_le=clock_timestamp(),prochain_essai=null where event_id=? and statut=0",
                eventId);
    }
}
