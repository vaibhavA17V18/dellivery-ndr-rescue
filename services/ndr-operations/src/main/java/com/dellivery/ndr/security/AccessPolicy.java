package com.dellivery.ndr.security;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
public final class AccessPolicy {
    private AccessPolicy(){}
    public static void requireOps(String secret,String supplied){
        if(secret==null||secret.isBlank()||supplied==null||!MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    public static void requireEval(boolean enabled){
        if(!enabled)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
