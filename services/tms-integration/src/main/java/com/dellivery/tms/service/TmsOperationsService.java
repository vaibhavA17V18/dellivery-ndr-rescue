package com.dellivery.tms.service;

import com.dellivery.tms.config.TmsApiProperties;
import com.dellivery.tms.repository.NdrEventRepository;
import com.dellivery.tms.repository.TmsConnectionRepository;
import com.dellivery.tms.ratelimit.TmsRateLimiter;
import com.dellivery.tms.retry.TmsRetryExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@org.springframework.stereotype.Service
public class TmsOperationsService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final TmsConnectionRepository connections;
    private final NdrEventRepository events;
    private final TmsApiProperties props;
    private final TmsRateLimiter limit;
    private final TmsRetryExecutor retry;
    private final RestClient http;
    private final String token;
    public TmsOperationsService(JdbcTemplate db, ObjectMapper json,
            TmsConnectionRepository connections, NdrEventRepository events, TmsApiProperties props,
            TmsRateLimiter limit, TmsRetryExecutor retry,
            @Value("${internal.service.token}") String token,
            @Value("${tms.api.base-url}") String baseUrl) {
        this.db=db; this.json=json; this.connections=connections; this.events=events; this.props=props;
        this.limit=limit; this.retry=retry; this.token=token;
        var f=new SimpleClientHttpRequestFactory(); f.setConnectTimeout(Duration.ofSeconds(5)); f.setReadTimeout(Duration.ofSeconds(10));
        this.http=RestClient.builder().baseUrl(baseUrl).requestFactory(f).build();
    }
    private void auth(String value) {
        if(value==null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),value.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    private byte[] crypt(byte[] data, boolean encrypt) {
        try {
            var key=new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)),"AES");
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            byte[] iv=encrypt?new byte[12]:Arrays.copyOfRange(data,0,12);
            if(encrypt)new SecureRandom().nextBytes(iv);
            cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
            byte[] result=cipher.doFinal(encrypt?data:Arrays.copyOfRange(data,12,data.length));
            if(!encrypt)return result;
            byte[] combined=Arrays.copyOf(iv,12+result.length);
            System.arraycopy(result,0,combined,12,result.length);return combined;
        }catch(GeneralSecurityException e){throw new IllegalStateException("Credential encryption unavailable");}
    }
    private String key(UUID connection) {
        UUID primary=connections.findOrCreate(props.getApiKey());
        if(primary.equals(connection))return props.getApiKey();
        byte[] cipher=db.queryForObject("SELECT credential_ciphertext FROM tms.connections WHERE id=? AND enabled",byte[].class,connection);
        if(cipher==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Connection unavailable");
        return new String(crypt(cipher,false),StandardCharsets.UTF_8);
    }
    private JsonNode get(String key,String path,Object... args){
        return retry.execute(()->{
            limit.acquire(key);
            return http.get().uri(path,args).headers(h->h.setBearerAuth(key)).retrieve().body(JsonNode.class);
        });
    }
    public Map<String,Object> lookup(String auth,JsonNode body) {
        auth(auth);
        String awb=body.path("awb").asText(), apiKey=body.path("tms_api_key").asText("");
        if(!awb.matches("[A-Za-z0-9_-]{1,100}")||apiKey.length()>300)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if(apiKey.isBlank())apiKey=props.getApiKey();
        JsonNode result=get(apiKey,"/v1/ndr?status=open&awb={awb}&page=1&per_page=50",awb);
        JsonNode data=result.path("data"); if(!data.isArray()||data.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"No open NDR");
        JsonNode shipment=get(apiKey,"/v1/shipments/{awb}",awb);
        UUID connection=connections.findOrCreate(apiKey);
        if(!apiKey.equals(props.getApiKey())) db.update("UPDATE tms.connections SET credential_ciphertext=? WHERE id=?",crypt(apiKey.getBytes(StandardCharsets.UTF_8),true),connection);
        events.savePage(connection,data);
        JsonNode current=data.get(0);
        for(JsonNode candidate:data)if(candidate.path("attempted_at").asText().compareTo(current.path("attempted_at").asText())>0)current=candidate;
        String currentNdr=current.path("ndr_id").asText();
        String envelope=db.queryForObject("""
          SELECT o.payload::text FROM tms.events e JOIN tms.outbox o ON o.event_id=e.id
          WHERE e.connection_id=? AND e.ndr_id=?
          """,String.class,connection,currentNdr);
        return Map.of("event",json.readTree(envelope),"shipment",shipment);
    }
    public JsonNode shipment(String auth,UUID connection,String awb){
        auth(auth);return get(key(connection),"/v1/shipments/{awb}",awb);
    }
    public JsonNode pincode(String auth,UUID connection,String pincode){
        auth(auth);if(!pincode.matches("[0-9]{6}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String apiKey=key(connection);
        if(!limit.tryAcquire(apiKey))throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"TMS rate limit busy");
        return http.get().uri("/v1/pincodes/{pincode}",pincode).headers(h->h.setBearerAuth(apiKey)).retrieve().body(JsonNode.class);
    }
    // Read-back uses the same shared limiter. A busy API returns retryable pending, not a fake failure.
    private JsonNode readBack(String apiKey,String awb){
        try{
            if(!limit.tryAcquire(apiKey))return null;
            return http.get().uri("/v1/shipments/{awb}",awb).headers(h->h.setBearerAuth(apiKey)).retrieve().body(JsonNode.class);
        }catch(Exception e){return null;}
    }
    private Map<String,Object> verified(UUID conn,UUID action,JsonNode shipment){
        db.update("UPDATE tms.writes SET status='SUCCEEDED',response_payload=CAST(? AS JSONB),completed_at=NOW() WHERE connection_id=? AND action_id=?",shipment.toString(),conn,action);
        return Map.of("success",true,"status","SUCCEEDED","response",shipment,"verified",true);
    }
    private Map<String,Object> unknown(UUID conn,UUID action,int code,int wait){
        db.update("UPDATE tms.writes SET status='UNKNOWN',http_status=CASE WHEN ?>0 THEN ? ELSE http_status END WHERE connection_id=? AND action_id=? AND status<>'SUCCEEDED'",code,code,conn,action);
        var saved=db.queryForMap("SELECT attempt_count,http_status FROM tms.writes WHERE connection_id=? AND action_id=?",conn,action);
        int effectiveCode=saved.get("http_status") instanceof Number n?n.intValue():code;
        return Map.of("success",false,"status","UNKNOWN","http_status",effectiveCode,"retry_after_seconds",wait,"attempt_count",((Number)saved.get("attempt_count")).intValue());
    }
    private int retryAfter(RestClientResponseException e){
        try{
            String value=e.getResponseHeaders()==null?null:e.getResponseHeaders().getFirst("Retry-After");
            if(value==null)return 30;
            try{return (int)Math.max(30,Math.min(3600,Long.parseLong(value)));}
            catch(NumberFormatException ignored){
                long seconds=java.time.Duration.between(java.time.ZonedDateTime.now(),java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)).toSeconds();
                return (int)Math.max(30,Math.min(3600,seconds));
            }
        }catch(Exception ignored){return 30;}
    }
    public Map<String,Object> write(String auth,JsonNode body){
        auth(auth);
        var command=com.dellivery.tms.dto.WriteCommand.from(body);
        UUID conn=command.connectionId(),action=command.actionId();
        String awb=command.awb(),type=command.action();
        JsonNode payload=command.payload();
        String idem=com.dellivery.tms.idempotency.IdempotencyKeys.forAction(action), apiKey=key(conn);
        db.update("""
          INSERT INTO tms.writes(connection_id,action_id,awb,action_type,idempotency_key,request_payload)
          VALUES (?,?,?,?,?,CAST(? AS JSONB)) ON CONFLICT(connection_id,action_id) DO NOTHING
          """,conn,action,awb,type,idem,payload.toString());
        var r=db.queryForMap("""
          SELECT status,attempt_count,http_status,response_payload::text AS result, (awb=? AND action_type=? AND request_payload=CAST(? AS JSONB)) AS matches
          FROM tms.writes WHERE connection_id=? AND action_id=?
          """,awb,type,payload.toString(),conn,action);
        if(!Boolean.TRUE.equals(r.get("matches")))throw new ResponseStatusException(HttpStatus.CONFLICT);
        if("SUCCEEDED".equals(r.get("status")))return Map.of("success",true,"status","SUCCEEDED","response",json.readTree((String)r.get("result")));
        if("FAILED".equals(r.get("status"))){
            boolean badPin=r.get("result")!=null&&json.readTree((String)r.get("result")).path("invalid_pincode").asBoolean(false);
            int failedCode=r.get("http_status") instanceof Number n?n.intValue():0;
            boolean badAddress=type.equals("address")&&(failedCode==400||failedCode==422)&&!badPin;
            return Map.of("success",false,"status",badPin?"INVALID_PINCODE":badAddress?"INVALID_ADDRESS":"FAILED","http_status",failedCode);
        }
        int attempts=((Number)r.get("attempt_count")).intValue();
        if(body.path("reconcile_only").asBoolean(false)){
            JsonNode current=readBack(apiKey,awb);
            if(attempts>0&&WriteVerification.matches(awb,type,payload,current))return verified(conn,action,current);
            return unknown(conn,action,0,30);
        }
        // Before repeating a previously attempted write, reconcile its actual effect.
        if(attempts>0){
            JsonNode current=readBack(apiKey,awb);
            if(WriteVerification.matches(awb,type,payload,current))return verified(conn,action,current);
            // If a 2xx was seen or current state cannot be read, never issue another mutation.
            if(current==null||r.get("result")!=null||attempts>=6)return unknown(conn,action,0,30);
        }
        // No address mutation until serviceability is confirmed. Temporary verification failure stays pending.
        if(attempts==0&&type.equals("address")){
            String pin=payload.path("pincode").asText("");
            try{
                JsonNode check=pincode(auth,conn,pin);
                if(check==null||!check.has("valid")||!check.has("serviceable"))return unknown(conn,action,0,30);
                if(!check.path("valid").asBoolean(false)||!check.path("serviceable").asBoolean(false)){
                    db.update("UPDATE tms.writes SET status='FAILED',http_status=422,response_payload=CAST(? AS JSONB) WHERE connection_id=? AND action_id=?",
                        "{\"invalid_pincode\":true}",conn,action);
                    return Map.of("success",false,"status","INVALID_PINCODE","http_status",422);
                }
            }catch(Exception e){return unknown(conn,action,0,30);}
        }
        if(!limit.tryAcquire(apiKey))return unknown(conn,action,429,30);
        int code=0,wait=30;
        try{
            db.update("UPDATE tms.writes SET attempt_count=attempt_count+1 WHERE connection_id=? AND action_id=?",conn,action);
            JsonNode result=http.post().uri("/v1/shipments/{awb}/{action}",awb,type)
                .headers(h->{h.setBearerAuth(apiKey);h.set("Idempotency-Key",idem);})
                .contentType(MediaType.APPLICATION_JSON).body(payload.toString()).retrieve().body(JsonNode.class);
            // Persist acknowledgement even if subsequent GET fails. Do not replay acknowledged writes.
            db.update("UPDATE tms.writes SET response_payload=CAST(? AS JSONB),http_status=200 WHERE connection_id=? AND action_id=?",result==null?"{}":result.toString(),conn,action);
            code=200;
        }catch(RestClientResponseException e){
            code=e.getStatusCode().value();wait=retryAfter(e);
            if(attempts==0&&code>=400&&code<500&&code!=429&&code!=408&&code!=409){
                db.update("UPDATE tms.writes SET status='FAILED',http_status=? WHERE connection_id=? AND action_id=? AND status<>'SUCCEEDED'",code,conn,action);
                return Map.of("success",false,"status",type.equals("address")&&(code==400||code==422)?"INVALID_ADDRESS":"FAILED","http_status",code);
            }
            if(code==429)return unknown(conn,action,code,wait);
        }catch(Exception e){ /* ambiguous transport failure: verify, do not invent success */ }
        JsonNode current=readBack(apiKey,awb);
        if(WriteVerification.matches(awb,type,payload,current))return verified(conn,action,current);
        return unknown(conn,action,code,wait);
    }
}
