package com.dellivery.tms.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class NdrPollRepository {

    private final JdbcTemplate jdbc;

    public NdrPollRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID start(UUID connectionId) {
        return jdbc.queryForObject("""
            INSERT INTO tms.polls (
                connection_id,
                status,
                next_page
            )
            VALUES (?, 'RUNNING', 1)
            RETURNING id
            """,
                UUID.class,
                connectionId
        );
    }

    public void updateProgress(
            UUID pollId,
            int received,
            Integer nextPage
    ) {
        jdbc.update("""
            UPDATE tms.polls
            SET pages_fetched = pages_fetched + 1,
                events_received = events_received + ?,
                next_page = ?
            WHERE id = ?
              AND status = 'RUNNING'
            """,
                received,
                nextPage,
                pollId
        );
    }

    public void complete(UUID pollId) {
        jdbc.update("""
            UPDATE tms.polls
            SET status = 'COMPLETED',
                next_page = NULL,
                completed_at = NOW()
            WHERE id = ?
              AND status = 'RUNNING'
            """,
                pollId
        );
    }

    public void fail(UUID pollId) {
        jdbc.update("""
            UPDATE tms.polls
            SET status = 'FAILED',
                completed_at = NOW()
            WHERE id = ?
              AND status = 'RUNNING'
            """,
                pollId
        );
    }
}