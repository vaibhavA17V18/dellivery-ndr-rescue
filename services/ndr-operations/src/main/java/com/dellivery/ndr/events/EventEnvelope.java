package com.dellivery.ndr.events;
import tools.jackson.databind.JsonNode;
import java.util.UUID;
public record EventEnvelope(UUID eventId,UUID connectionId,JsonNode ndr) {
    public static EventEnvelope from(JsonNode envelope){
        return new EventEnvelope(UUID.fromString(envelope.path("event_id").asText()),UUID.fromString(envelope.path("connection_id").asText()),envelope.path("ndr"));
    }
}
