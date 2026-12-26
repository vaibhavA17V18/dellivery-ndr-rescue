package com.dellivery.tms.retry;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TmsRetryExecutorTest {

    private final TmsRetryExecutor retry =
            new TmsRetryExecutor();

    @Test
    void retriesServerFailure() {

        AtomicInteger calls = new AtomicInteger();

        String result = retry.execute(() -> {

            if (calls.incrementAndGet() == 1) {
                throw new HttpServerErrorException(
                        HttpStatus.INTERNAL_SERVER_ERROR
                );
            }

            return "SUCCESS";
        });

        assertEquals("SUCCESS", result);
        assertEquals(2, calls.get());
    }

    @Test
    void doesNotRetryBadRequest() {

        AtomicInteger calls = new AtomicInteger();

        assertThrows(
                HttpClientErrorException.class,
                () -> retry.execute(() -> {
                    calls.incrementAndGet();

                    throw new HttpClientErrorException(
                            HttpStatus.BAD_REQUEST
                    );
                })
        );

        assertEquals(1, calls.get());
    }

    @Test
    void retriesNetworkFailure() {

        AtomicInteger calls = new AtomicInteger();

        String result = retry.execute(() -> {

            if (calls.incrementAndGet() == 1) {
                throw new ResourceAccessException(
                        "Simulated connection failure"
                );
            }

            return "SUCCESS";
        });

        assertEquals("SUCCESS", result);
        assertEquals(2, calls.get());
    }

    @Test
    void respectsRetryAfter() {

        AtomicInteger calls = new AtomicInteger();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Retry-After", "2");

        long start = System.nanoTime();

        String result = retry.execute(() -> {

            if (calls.incrementAndGet() == 1) {
                throw HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Rate limited",
                        headers,
                        new byte[0],
                        StandardCharsets.UTF_8
                );
            }

            return "SUCCESS";
        });

        long elapsedMs =
                (System.nanoTime() - start) / 1_000_000;

        assertEquals("SUCCESS", result);
        assertEquals(2, calls.get());
        assertTrue(elapsedMs >= 1900);
    }
}