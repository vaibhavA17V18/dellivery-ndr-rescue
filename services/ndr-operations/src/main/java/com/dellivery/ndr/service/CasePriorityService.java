package com.dellivery.ndr.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;

@Service
public class CasePriorityService {

    public enum Urgency {
        NORMAL,
        URGENT,
        CRITICAL
    }

    public record EffectivePriority(
            Urgency urgency,
            int attemptNo,
            long waitingSeconds
    ) {}

    public int calculate(int attemptNo) {

        if (attemptNo <= 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery attempt number"
            );
        }

        return Math.multiplyExact(attemptNo, 100);
    }

    public EffectivePriority calculateEffective(
            int attemptNo,
            OffsetDateTime attemptedAt,
            OffsetDateTime currentTime
    ) {
        if (attemptNo <= 0) {
            throw new IllegalArgumentException(
                    "Invalid delivery attempt number"
            );
        }

        long waitingSeconds = Math.max(
                0,
                Duration.between(
                        attemptedAt,
                        currentTime
                ).getSeconds()
        );

        Urgency urgency;

        if (waitingSeconds >= 1800) {
            urgency = Urgency.CRITICAL;
        } else if (waitingSeconds >= 1500) {
            urgency = Urgency.URGENT;
        } else {
            urgency = Urgency.NORMAL;
        }

        return new EffectivePriority(
                urgency,
                attemptNo,
                waitingSeconds
        );
    }
}