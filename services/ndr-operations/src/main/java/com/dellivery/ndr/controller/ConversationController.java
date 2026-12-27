package com.dellivery.ndr.controller;

import com.dellivery.ndr.repository.NdrInboxRepository;
import com.dellivery.ndr.service.RecoveryCaseProcessor;
import com.dellivery.ndr.service.ConversationText;
import com.dellivery.ndr.service.ChannelService;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.http.HttpEntity;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.databind.*;
import tools.jackson.databind.node.ObjectNode;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

import com.dellivery.ndr.conversation.ConversationService;

@RestController
public class ConversationController {
    private final ConversationService service;
    public ConversationController(ConversationService service) { this.service=service; }
    @PostMapping("/api/eval/conversations")
    public Map<String,Object> evalStart(@RequestBody JsonNode body){
        return service.evalStart(body);
    }
    @PostMapping("/api/ops/conversations")
    public Map<String,Object> opsStart(@RequestHeader(value="X-Ops-Token",required=false)String token,@RequestBody JsonNode body){
        return service.opsStart(token,body);
    }
    @PostMapping("/api/eval/conversations/{id}/messages")
    public Map<String,Object> evalMessage(@PathVariable UUID id,@RequestBody JsonNode body){
        return service.evalMessage(id,body);
    }
    @PostMapping("/api/chat/{id}/messages")
    public Map<String,Object> chat(@PathVariable UUID id,@RequestBody JsonNode body){
        return service.chat(id,body);
    }
    @GetMapping("/api/chat/{id}")
    public Map<String,Object> chatHistory(@PathVariable UUID id){
        return service.chatHistory(id);
    }
    @GetMapping("/api/ops/cases")
    public List<Map<String,Object>> cases(@RequestHeader(value="X-Ops-Token",required=false)String token,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="")String reason,@RequestParam(defaultValue="0")int page){
        return service.cases(token,status,reason,page);
    }
    @GetMapping("/api/ops/handoffs")
    public Map<String,Object> handoffs(@RequestHeader(value="X-Ops-Token",required=false)String token){return service.handoffs(token);}
    @GetMapping("/api/ops/metrics")
    public Map<String,Object> metrics(@RequestHeader(value="X-Ops-Token",required=false)String token){
        return service.metrics(token);
    }
    @GetMapping("/api/ops/cases/{caseId}/timeline")
    public List<Map<String,Object>> timeline(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID caseId){
        return service.timeline(token,caseId);
    }
    @PostMapping("/api/ops/conversations/{id}/takeover")
    public Map<String,Object> takeover(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id,@RequestBody JsonNode body){
        return service.takeover(token,id,body);
    }
    @PostMapping("/api/ops/conversations/{id}/messages")
    public Map<String,Object> humanMessage(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id,@RequestBody JsonNode body){
        return service.humanMessage(token,id,body);
    }
    @PostMapping("/api/ops/conversations/{id}/resolution")
    public Map<String,Object> humanResolution(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id,@RequestBody JsonNode body){
        return service.humanResolution(token,id,body);
    }
    @PostMapping("/api/ops/conversations/{id}/reconcile")
    public Map<String,Object> humanReconcile(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id){
        return service.humanReconcile(token,id);
    }
    @GetMapping("/api/ops/brands")
    public List<Map<String,Object>> brands(@RequestHeader(value="X-Ops-Token",required=false)String token){
        return service.brands(token);
    }
    @PutMapping("/api/ops/brands/{id}") 
    public Map<String,Object> brand(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id,@RequestBody JsonNode body){
        return service.brand(token,id,body);
    }
    @PostMapping(value="/api/ops/brands/{id}/policies",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public JsonNode uploadPolicy(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id,@RequestParam MultipartFile file){
        return service.uploadPolicy(token,id,file);
    }
    @GetMapping("/api/channels/meta")
    public String metaVerify(@RequestParam("hub.mode")String mode,@RequestParam("hub.verify_token")String verify,@RequestParam("hub.challenge")String challenge){
        return service.metaVerify(mode,verify,challenge);
    }
    @PostMapping("/api/channels/meta")
    public Map<String,Object> metaInbound(@RequestHeader(value="X-Hub-Signature-256",required=false)String signature,@RequestBody String raw){
        return service.metaInbound(signature,raw);
    }
    @GetMapping("/api/ops/anomalies")
    public JsonNode anomalies(@RequestHeader(value="X-Ops-Token",required=false)String token){
        return service.anomalies(token);
    }
    @GetMapping("/api/ops/evaluation/{id}")
    public Map<String,Object> evaluation(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id){
        return service.evaluation(token,id);
    }
    @PostMapping("/api/ops/conversations/{id}/notify")
    public Map<String,Object> notifyMeta(@RequestHeader(value="X-Ops-Token",required=false)String token,@PathVariable UUID id){
        return service.notifyMeta(token,id);
    }
}
