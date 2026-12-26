package com.dellivery.tms.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class NdrOutboxRepository {

    private final JdbcTemplate jdbc;

    public NdrOutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record OutboxEvent(
            UUID id,
            UUID eventId,
            String payload,
            int attemptCount,
            OffsetDateTime lockedUntil
    ) {}

    public List<OutboxEvent> claimNext() {
        return jdbc.query("""
            WITH candidate AS (
                SELECT o.id
                FROM tms.outbox o
                JOIN tms.events e
                    ON e.id = o.event_id
                WHERE (
                    o.status IN ('PENDING', 'FAILED')
                    AND o.next_attempt_at <= NOW()
                )
                OR (
                    o.status = 'PROCESSING'
                    AND o.locked_until <= NOW()
                )
                ORDER BY
                    CASE
                        WHEN e.attempted_at <=
                            NOW() - INTERVAL '30 minutes'
                            THEN 3
                        WHEN e.attempted_at <=
                            NOW() - INTERVAL '25 minutes'
                            THEN 2
                        ELSE 1
                    END DESC,
                    e.attempt_no DESC,
                    e.attempted_at ASC,
                    o.created_at ASC
                LIMIT 1
                FOR UPDATE OF o SKIP LOCKED
            )
            UPDATE tms.outbox o
            SET status = 'PROCESSING',
                attempt_count = attempt_count + 1,
                locked_until =
                    NOW() + INTERVAL '60 seconds'
            FROM candidate c
            WHERE o.id = c.id
            RETURNING o.id,
                      o.event_id,
                      o.payload,
                      o.attempt_count,
                      o.locked_until
            """,
                (rs, rowNum) -> new OutboxEvent(
                        rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class),
                        rs.getString("payload"),
                        rs.getInt("attempt_count"),
                        rs.getObject(
                                "locked_until",
                                OffsetDateTime.class
                        )
                )
        );
    }

    @Transactional
    public boolean markSent(OutboxEvent event) {
        int updated = jdbc.update("""
            UPDATE tms.outbox
            SET status = 'SENT',
                sent_at = NOW(),
                locked_until = NULL
            WHERE id = ?
              AND status = 'PROCESSING'
              AND locked_until = ?
              AND locked_until > NOW()
            """,
                event.id(),
                event.lockedUntil()
        );

        if (updated != 1) {
            return false;
        }

        jdbc.update("""
            UPDATE tms.events
            SET processing_status = 'PROCESSED',
                processed_at = NOW()
            WHERE id = ?
            """,
                event.eventId()
        );

        return true;
    }

    public void markFailed(OutboxEvent event) {
        long delaySeconds = Math.min(
                300L,
                5L * (1L << Math.min(
                        event.attemptCount() - 1, 6
                ))
        );

        jdbc.update("""
            UPDATE tms.outbox
            SET status = 'FAILED',
                locked_until = NULL,
                next_attempt_at =
                    NOW() + (? * INTERVAL '1 second')
            WHERE id = ?
              AND status = 'PROCESSING'
              AND locked_until = ?
              AND locked_until > NOW()
            """,
                delaySeconds,
                event.id(),
                event.lockedUntil()
        );
    }
}