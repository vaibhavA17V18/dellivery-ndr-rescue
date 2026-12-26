package com.dellivery.tms.ratelimit;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Component
public class TmsRateLimiter {

    private static final int LIMIT = 30;
    private static final long WINDOW_MS = 60_000;

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> script;

    public TmsRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;

        this.script = new DefaultRedisScript<>();
        this.script.setLocation(
                new ClassPathResource("redis/rate_limiter.lua")
        );
        this.script.setResultType(Long.class);
    }

    public void acquire(String apiKey) {
        acquire(apiKey, LIMIT);
    }

    public void acquireForPolling(String apiKey) {
        acquire(apiKey, 20);
    }

    // Interactive calls do not wait indefinitely behind the poller.
    public boolean tryAcquire(String apiKey) {
        Long waitMs=redis.execute(script,List.of("rate:tms:"+fingerprint(apiKey)),
            String.valueOf(LIMIT),String.valueOf(WINDOW_MS),UUID.randomUUID().toString());
        if(waitMs==null)throw new IllegalStateException("Rate limiter unavailable");
        return waitMs==0;
    }

    private void acquire(String apiKey, int requestLimit) {

        String key = "rate:tms:" + fingerprint(apiKey);

        while (true) {

            Long waitMs = redis.execute(
                    script,
                    List.of(key),
                    String.valueOf(requestLimit),
                    String.valueOf(WINDOW_MS),
                    UUID.randomUUID().toString()
            );

            if (waitMs == null) {
                throw new IllegalStateException(
                        "Rate limiter unavailable"
                );
            }

            if (waitMs == 0) {
                return;
            }

            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                throw new IllegalStateException(
                        "Rate limit wait interrupted", e
                );
            }
        }
    }

    private String fingerprint(String apiKey) {
        try {
            byte[] hash = MessageDigest
                    .getInstance("SHA-256")
                    .digest(apiKey.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "SHA-256 unavailable", e
            );
        }
    }
}