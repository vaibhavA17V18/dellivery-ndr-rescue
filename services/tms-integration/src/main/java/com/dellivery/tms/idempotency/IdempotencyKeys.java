package com.dellivery.tms.idempotency;
import java.util.UUID;
public final class IdempotencyKeys {
    private IdempotencyKeys(){}
    public static String forAction(UUID action){return action.toString();}
}
