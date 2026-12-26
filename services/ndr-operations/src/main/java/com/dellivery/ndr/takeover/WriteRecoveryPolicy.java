package com.dellivery.ndr.takeover;
import java.time.Duration;
import java.time.Instant;
public final class WriteRecoveryPolicy {
    private WriteRecoveryPolicy(){}
    public static final Duration MAX_PENDING=Duration.ofMinutes(15);
    public static boolean expired(Instant started,Instant now){return !now.isBefore(started.plus(MAX_PENDING));}
    public static int delaySeconds(int round,int retryAfter){
        int backoff=Math.min(120,15*(1<<Math.min(3,Math.max(0,round))));
        return Math.max(backoff,Math.min(3600,Math.max(0,retryAfter)));
    }
}
