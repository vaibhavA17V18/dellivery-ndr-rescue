package com.dellivery.tms.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class NdrEventRepository {

    private final JdbcTemplate jdbc;

    public NdrEventRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public int savePage(
            UUID connectionId,
            JsonNode records
    ) {

        int inserted = 0;

        for (JsonNode record : records) {

            String ndrId = requiredText(record, "ndr_id");
            String awb = requiredText(record, "awb");
            String brand = requiredText(record, "brand");
            String reason = requiredText(record, "reason_code");

            JsonNode attempt = record.get("attempt_no");

            if (attempt == null
                    || !attempt.isIntegralNumber()
                    || !attempt.canConvertToInt()
                    || attempt.asInt() <= 0) {

                throw new IllegalArgumentException(
                        "Invalid attempt_no"
                );
            }

            OffsetDateTime attemptedAt = OffsetDateTime.parse(
                    requiredText(record, "attempted_at")
            );

            List<UUID> ids = jdbc.query("""
                INSERT INTO tms.events (
                    connection_id,
                    ndr_id,
                    awb,
                    brand,
                    reason_code,
                    attempt_no,
                    attempted_at,
                    payload
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS JSONB))
                ON CONFLICT (connection_id, ndr_id)
                DO NOTHING
                RETURNING id
                """,
                    (rs, rowNum) ->
                            rs.getObject("id", UUID.class),
                    connectionId,
                    ndrId,
                    awb,
                    brand,
                    reason,
                    attempt.asInt(),
                    attemptedAt,
                    record.toString()
            );

            if (ids.isEmpty()) {
                continue;
            }

            UUID eventId = ids.get(0);

            jdbc.update("""
                INSERT INTO tms.outbox (
                    event_id,
                    event_type,
                    payload
                )
                SELECT
                    id,
                    'NDR_DISCOVERED',
                    jsonb_build_object(
                        'event_id', id,
                        'connection_id', connection_id,
                        'ndr', payload
                    )
                FROM tms.events
                WHERE id = ?
                """,
                    eventId
            );

            inserted++;
        }

        return inserted;
    }

    private String requiredText(
            JsonNode record,
            String field
    ) {

        JsonNode value = record.get(field);

        if (value == null
                || !value.isTextual()
                || value.asText().isBlank()) {

            throw new IllegalArgumentException(
                    "Invalid field: " + field
            );
        }

        return value.asText();
    }
}