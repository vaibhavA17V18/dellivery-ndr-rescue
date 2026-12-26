package com.dellivery.ndr.takeover;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
class WriteRecoveryPolicyTest {
    @Test void manyChecksDoNotExhaustAnEarlyDeadline(){
        Instant start=Instant.parse("2026-01-01T00:00:00Z");
        assertFalse(WriteRecoveryPolicy.expired(start,start.plusSeconds(89)));
        assertFalse(WriteRecoveryPolicy.expired(start,start.plusSeconds(899)));
        assertTrue(WriteRecoveryPolicy.expired(start,start.plusSeconds(900)));
    }
    @Test void backoffHonorsRetryAfter(){
        assertEquals(30,WriteRecoveryPolicy.delaySeconds(0,30));
        assertEquals(120,WriteRecoveryPolicy.delaySeconds(30,30));
        assertEquals(300,WriteRecoveryPolicy.delaySeconds(1,300));
    }
}
