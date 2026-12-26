package com.dellivery.ndr.service;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;

class CasePriorityServiceTest {

    private final CasePriorityService priority =
            new CasePriorityService();

    private final OffsetDateTime now =
            OffsetDateTime.parse(
                    "2026-12-25T21:00:00+05:30"
            );

    @Test
    void normalPriority() {

        assertEquals(
                CasePriorityService.Urgency.NORMAL,
                priority.calculateEffective(
                        2, now.minusSeconds(1499), now
                ).urgency()
        );
    }

    @Test
    void urgentPriorityBoundary() {

        assertEquals(
                CasePriorityService.Urgency.URGENT,
                priority.calculateEffective(
                        2, now.minusMinutes(25), now
                ).urgency()
        );
    }

    @Test
    void criticalPriorityBoundary() {

        assertEquals(
                CasePriorityService.Urgency.CRITICAL,
                priority.calculateEffective(
                        2, now.minusMinutes(30), now
                ).urgency()
        );
    }

    @Test
    void rejectsInvalidAttempt() {

        assertThrows(
                IllegalArgumentException.class,
                () -> priority.calculate(0)
        );
    }
}