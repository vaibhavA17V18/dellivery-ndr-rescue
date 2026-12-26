package com.dellivery.ndr.actions;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
public final class ActionIdentity {
    private ActionIdentity(){}
    public static UUID forPayload(UUID id,String action,String payload){
        return UUID.nameUUIDFromBytes((id+"|"+action+"|"+payload).getBytes(StandardCharsets.UTF_8));
    }
}
