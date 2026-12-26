package com.dellivery.ndr.controller;

import com.dellivery.ndr.repository.NdrInboxRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/internal/ndr")
public class NdrEventController {

    private final NdrInboxRepository inboxRepository;
    private final String internalToken;

    public NdrEventController(
            NdrInboxRepository inboxRepository,
            @Value("${internal.service.token}")
            String internalToken
    ) {
        if (internalToken == null ||
                internalToken.isBlank()) {
            throw new IllegalArgumentException(
                    "Internal service token is required"
            );
        }

        this.inboxRepository = inboxRepository;
        this.internalToken = internalToken;
    }

    @PostMapping("/events")
    public Map<String, Object> receive(
            @RequestHeader(
                    value = "X-Internal-Token",
                    required = false
            ) String suppliedToken,
            @RequestBody JsonNode body
    ) {
        if (suppliedToken == null ||
                !MessageDigest.isEqual(
                        internalToken.getBytes(
                                StandardCharsets.UTF_8
                        ),
                        suppliedToken.getBytes(
                                StandardCharsets.UTF_8
                        )
                )) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED
            );
        }

        if (body == null || !body.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID eventId;
        UUID connectionId;

        try {
            eventId = UUID.fromString(
                    body.path("event_id").asText()
            );

            connectionId = UUID.fromString(
                    body.path("connection_id").asText()
            );
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid event identifiers"
            );
        }

        JsonNode ndr = body.path("ndr");
        String ndrId = ndr.path("ndr_id").asText();

        if (!ndr.isObject() ||
                !ndr.path("ndr_id").isTextual() ||
                ndrId.isBlank() ||
                ndrId.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid NDR payload"
            );
        }

        JsonNode attempt = ndr.path("attempt_no");
        if (!attempt.isIntegralNumber() || !attempt.canConvertToInt()
                || attempt.asInt() <= 0 || attempt.asInt() > Integer.MAX_VALUE / 100
                || !ndr.path("attempted_at").isTextual())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid priority fields");
        try { OffsetDateTime.parse(ndr.path("attempted_at").asText()); }
        catch (DateTimeParseException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timestamp"); }
        boolean inserted;

        try {
            inserted = inboxRepository.save(
                    eventId,
                    connectionId,
                    ndrId,
                    body
            );
        } catch (NdrInboxRepository.ConflictingEventException e) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Conflicting event"
            );
        }

        return Map.of(
                "event_id", eventId.toString(),
                "accepted", true,
                "duplicate", !inserted
        );
    }
}