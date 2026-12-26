package com.dellivery.tms.dto;
import tools.jackson.databind.JsonNode;
import java.util.UUID;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
public record WriteCommand(UUID connectionId,UUID actionId,String awb,String action,JsonNode payload){
    public static WriteCommand from(JsonNode body){
        try{
            var command=new WriteCommand(UUID.fromString(body.path("connection_id").asText()),UUID.fromString(body.path("action_id").asText()),body.path("awb").asText(),body.path("action").asText(),body.path("payload"));
            if(!command.awb.matches("[A-Za-z0-9_-]{1,100}")||!Set.of("reattempt","address","payment-mode","rto","opt-out").contains(command.action)||!command.payload.isObject())throw new IllegalArgumentException();
            return command;
        }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}
    }
}
