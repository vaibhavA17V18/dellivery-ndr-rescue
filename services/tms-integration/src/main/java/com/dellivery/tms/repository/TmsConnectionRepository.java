package com.dellivery.tms.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Repository
public class TmsConnectionRepository {

    private final JdbcTemplate jdbc;

    public TmsConnectionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID findOrCreate(String apiKey) {

        String fingerprint = fingerprint(apiKey);

        jdbc.update("""
            INSERT INTO tms.connections
                (name, key_fingerprint)
            VALUES (?, ?)
            ON CONFLICT (key_fingerprint) DO NOTHING
            """,
                "default-sandbox",
                fingerprint
        );

        return jdbc.queryForObject("""
            SELECT id
            FROM tms.connections
            WHERE key_fingerprint = ?
              AND enabled = TRUE
            """,
                UUID.class,
                fingerprint
        );
    }

    private String fingerprint(String apiKey) {

        try {
            byte[] hash = MessageDigest
                    .getInstance("SHA-256")
                    .digest(apiKey.getBytes(
                            StandardCharsets.UTF_8
                    ));

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "SHA-256 unavailable", e
            );
        }
    }
}