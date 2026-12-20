package com.portfolio.employeeservice;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.sagamessaging.journal.LeaveEventDeserializer;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LeaveEventDeserializerTest {
    @Test
    void acceptsOutboxJsonAndMessagesQuotedByThePreviousSerializer() {
        var json = JsonMapper.builder().build();
        var start = LocalDate.of(2027, 3, 1);
        var snapshot = new LeaveEvent.Snapshot(81, 12, start, start.plusDays(1), "ANNUAL", null);
        var event = LeaveEvent.create("test-recovery", null, snapshot, null);
        var reader = new LeaveEventDeserializer();
        byte[] original = json.writeValueAsBytes(event);
        byte[] quoted = json.writeValueAsBytes(json.writeValueAsString(event));

        assertEquals(event, reader.deserialize(Topics.REQUESTED, original));
        assertEquals(event, reader.deserialize(Topics.REQUESTED, quoted));
    }
}
