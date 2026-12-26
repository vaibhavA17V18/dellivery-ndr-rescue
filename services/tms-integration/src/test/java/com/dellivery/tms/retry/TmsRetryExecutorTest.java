package com.dellivery.tms.retry;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.HttpHeaders;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class TmsRetryExecutorTest {
    private final TmsRetryExecutor retry = new TmsRetryExecutor();

    @Test void succeedsImmediately() {
        assertEquals("ok", retry.execute(() -> "ok"));
    }

    @Test void retriesTemporaryFailure() {
        var count = new AtomicInteger();
        assertEquals("ok", retry.execute(() -> {
            if (count.incrementAndGet() == 1)
                throw new ResourceAccessException("simulated lost response");
            return "ok";
        }));
        assertEquals(2, count.get());
    }

    @Test void doesNotRetryBadRequest() {
        var count = new AtomicInteger();
        assertThrows(RestClientResponseException.class, () -> retry.execute(() -> {
            count.incrementAndGet();
            throw new RestClientResponseException("test",400,"Bad Request",new HttpHeaders(),new byte[0],StandardCharsets.UTF_8);
        }));
        assertEquals(1, count.get());
    }

    @Test void doesNotRetryBeforeLongRetryAfter() {
        var count = new AtomicInteger();
        var headers = new HttpHeaders();
        headers.set("Retry-After", "120");
        assertThrows(RestClientResponseException.class, () -> retry.execute(() -> {
            count.incrementAndGet();
            throw new RestClientResponseException("test",429,"Too Many Requests",headers,new byte[0],StandardCharsets.UTF_8);
        }));
        assertEquals(1, count.get());
    }
}
