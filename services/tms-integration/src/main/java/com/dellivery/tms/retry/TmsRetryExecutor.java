package com.dellivery.tms.retry;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

@Component
public class TmsRetryExecutor {

    private static final int MAX_ATTEMPTS = 4;
    private static final long BASE_DELAY_MS = 1000;
    private static final long MAX_DELAY_MS = 30_000;

    public <T> T execute(Supplier<T> operation) {

        for (int attempt = 1; ; attempt++) {

            try {
                return operation.get();

            } catch (RestClientResponseException e) {

                int status = e.getStatusCode().value();

                boolean retryable =
                        status == 429 ||
                                (status >= 500 && status <= 599);

                if (!retryable || attempt >= MAX_ATTEMPTS) {
                    throw e;
                }

                long delay = backoff(attempt);

                if (status == 429 || status == 503) {
                    delay = Math.max(delay, retryAfter(e));
                }

                if (delay > MAX_DELAY_MS) {
                    throw e;
                }

                sleep(delay);

            } catch (ResourceAccessException e) {

                if (attempt >= MAX_ATTEMPTS) {
                    throw e;
                }

                sleep(backoff(attempt));
            }
        }
    }

    private long backoff(int attempt) {

        long delay = BASE_DELAY_MS * (1L << (attempt - 1));

        long jitter = ThreadLocalRandom.current()
                .nextLong(0, 501);

        return Math.min(delay + jitter, MAX_DELAY_MS);
    }

    private long retryAfter(RestClientResponseException e) {

        if (e.getResponseHeaders() == null) {
            return 0;
        }

        String value = e.getResponseHeaders()
                .getFirst("Retry-After");

        if (value == null || value.isBlank()) {
            return 0;
        }

        value = value.trim();

        try {
            long seconds = Long.parseLong(value);

            if (seconds < 0) {
                return 0;
            }

            return Math.multiplyExact(seconds, 1000L);

        } catch (ArithmeticException ex) {
            return Long.MAX_VALUE;

        } catch (NumberFormatException ignored) {
            // Try HTTP-date format below.
        }

        try {
            ZonedDateTime retryTime = ZonedDateTime.parse(
                    value,
                    DateTimeFormatter.RFC_1123_DATE_TIME
            );

            return Math.max(
                    0,
                    Duration.between(
                            ZonedDateTime.now(),
                            retryTime
                    ).toMillis()
            );

        } catch (DateTimeParseException ex) {
            return 0;
        }
    }

    private void sleep(long delay) {

        try {
            Thread.sleep(delay);

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Retry interrupted", e
            );
        }
    }
}