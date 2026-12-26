package com.dellivery.tms.controller;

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

import com.dellivery.tms.service.TmsOperationsService;

@RestController
@RequestMapping("/internal/tms")
public class TmsOperationsController {
    private final TmsOperationsService service;
    public TmsOperationsController(TmsOperationsService service) { this.service=service; }
    @PostMapping("/lookup")
    public Map<String,Object> lookup(@RequestHeader(value="X-Internal-Token",required=false) String auth,@RequestBody JsonNode body) {
        return service.lookup(auth,body);
    }
    @GetMapping("/shipments/{connection}/{awb}")
    public JsonNode shipment(@RequestHeader(value="X-Internal-Token",required=false)String auth,@PathVariable UUID connection,@PathVariable String awb){
        return service.shipment(auth,connection,awb);
    }
    @GetMapping("/pincodes/{connection}/{pincode}")
    public JsonNode pincode(@RequestHeader(value="X-Internal-Token",required=false)String auth,@PathVariable UUID connection,@PathVariable String pincode){
        return service.pincode(auth,connection,pincode);
    }
    @PostMapping("/write")
    public Map<String,Object> write(@RequestHeader(value="X-Internal-Token",required=false)String auth,@RequestBody JsonNode body){
        return service.write(auth,body);
    }
}
