package com.dellivery.ndr.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

@Repository
public class NdrInboxRepository {

    public static final class ConflictingEventException
            extends RuntimeException {

        public ConflictingEventException(String message) {
            super(message);
        }
    }


    private final JdbcTemplate jdbc;

    public NdrInboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record InboxEvent(
            UUID eventId,
            UUID connectionId,
            String ndrId,
            String payload,
            int attemptCount
    ) {}

    @Transactional
    public boolean save(
            UUID eventId,
            UUID connectionId,
            String ndrId,
            JsonNode payload
    ) {
        int inserted = jdbc.update("""
            INSERT INTO ndr.inbox (
                event_id,
                connection_id,
                ndr_id,
                event_type,
                payload
            )
            VALUES (?, ?, ?, 'NDR_DISCOVERED',
                    CAST(? AS JSONB))
            ON CONFLICT DO NOTHING
            """,
                eventId,
                connectionId,
                ndrId,
                payload.toString()
        );

        if (inserted == 1) {
            return true;
        }

        Boolean existing = jdbc.queryForObject("""
            SELECT EXISTS (
                SELECT 1
                FROM ndr.inbox
                WHERE event_id = ?
                  AND connection_id = ?
                  AND ndr_id = ?
                  AND payload = CAST(? AS JSONB)
            )
            """,
                Boolean.class,
                eventId,
                connectionId,
                ndrId,
                payload.toString()
        );

        if (!Boolean.TRUE.equals(existing)) {
            throw new ConflictingEventException("Conflicting NDR event");
        }

        return false;
    }

    public List<InboxEvent> findNextPending() {
        return jdbc.query("""
            SELECT event_id,
                   connection_id,
                   ndr_id,
                   payload,
                   attempt_count
            FROM ndr.inbox
            WHERE status = 'PENDING'
              AND next_attempt_at <= NOW()
            ORDER BY
                CASE
                    WHEN (
                        payload -> 'ndr' ->> 'attempted_at'
                    )::TIMESTAMPTZ <=
                        NOW() - INTERVAL '30 minutes'
                        THEN 3
                    WHEN (
                        payload -> 'ndr' ->> 'attempted_at'
                    )::TIMESTAMPTZ <=
                        NOW() - INTERVAL '25 minutes'
                        THEN 2
                    ELSE 1
                END DESC,
                (
                    payload -> 'ndr' ->> 'attempt_no'
                )::INTEGER DESC,
                (
                    payload -> 'ndr' ->> 'attempted_at'
                )::TIMESTAMPTZ ASC,
                received_at ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """,
                (rs, rowNum) -> new InboxEvent(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("connection_id", UUID.class),
                        rs.getString("ndr_id"),
                        rs.getString("payload"),
                        rs.getInt("attempt_count")
                )
        );
    }

    public void markProcessed(UUID eventId) {
        jdbc.update("""
            UPDATE ndr.inbox
            SET status = 'PROCESSED',
                processed_at = NOW(),
                last_error = NULL
            WHERE event_id = ?
              AND status = 'PENDING'
            """,
                eventId
        );
    }

    public void markProcessingFailed(
            UUID eventId,
            int previousAttempts,
            String errorType
    ) {
        jdbc.update("""
            UPDATE ndr.inbox
            SET attempt_count = attempt_count + 1,
                status = CASE
                    WHEN attempt_count + 1 >= 5
                    THEN 'FAILED'
                    ELSE 'PENDING'
                END,
                next_attempt_at =
                    NOW() + INTERVAL '30 seconds',
                last_error = ?
            WHERE event_id = ?
              AND status = 'PENDING'
              AND attempt_count = ?
            """,
                errorType,
                eventId,
                previousAttempts
        );
    }
}