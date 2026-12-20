package com.portfolio.sagamessaging;

import com.portfolio.contratevent.LeaveEvent;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** One local outbox and inbox per participating PostgreSQL database. */
public class SagaOutbox {
    private static final Logger log = LoggerFactory.getLogger(SagaOutbox.class);
    private final JdbcTemplate db;
    private final KafkaTemplate<String, LeaveEvent> kafka;
    private final ObjectMapper json;

    public SagaOutbox(JdbcTemplate db, KafkaTemplate<String, LeaveEvent> kafka, ObjectMapper json) {
        this.db = db;
        this.kafka = kafka;
        this.json = json;
        db.execute("create table if not exists saga_inbox (event_id uuid primary key)");
        db.execute("""
            create table if not exists saga_outbox (
                seq bigserial primary key, topic text not null, payload text not null)
            """);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstDelivery(UUID id) {
        return db.update("insert into saga_inbox values (?) on conflict do nothing", id) == 1;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String topic, LeaveEvent event) {
        db.update("insert into saga_outbox(topic,payload) values (?,?)", topic, json.writeValueAsString(event));
    }

    @Scheduled(fixedDelayString = "${saga.outbox.delay-ms:250}")
    @Transactional
    public void publish() {
        db.query("select seq, topic, payload from saga_outbox order by seq limit 20 for update skip locked", rs -> {
            LeaveEvent event = json.readValue(rs.getString("payload"), LeaveEvent.class);
            try {
                kafka.send(rs.getString("topic"), Long.toString(event.leave().id()), event).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            } catch (Exception ex) {
                throw new IllegalStateException("Publication failed for event " + event.eventId(), ex);
            }
            db.update("delete from saga_outbox where seq=?", rs.getLong("seq"));
            log.debug("Published {} {}", rs.getString("topic"), event.eventId());
        });
    }
}
