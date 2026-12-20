package com.portfolio.sagamessaging.journal;

import com.portfolio.contratevent.LeaveEvent;
import org.apache.kafka.common.serialization.Deserializer;
import tools.jackson.databind.json.JsonMapper;

public final class LeaveEventDeserializer implements Deserializer<LeaveEvent> {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    public LeaveEvent deserialize(String topic, byte[] data) {
        if (data == null) return null;
        // During the V8.1 rollout some producers serialized the outbox JSON as a quoted string.
        if (data.length > 0 && data[0] == '"') {
            String payload = JSON.readValue(data, String.class);
            return JSON.readValue(payload, LeaveEvent.class);
        }
        return JSON.readValue(data, LeaveEvent.class);
    }
}
