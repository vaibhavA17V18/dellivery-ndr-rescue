package com.dellivery.ndr.brand;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
public final class BrandConfigurationService {
    private final JdbcTemplate db;
    public BrandConfigurationService(JdbcTemplate db){this.db=db;}
    public List<Map<String,Object>> brands(){
        return db.queryForList("SELECT b.id,b.name,coalesce(c.tone,'friendly') AS tone,c.languages::text AS languages,c.allowed_actions::text AS allowed_actions,coalesce(p.status,'NOT_TRACKED') AS policy_status,coalesce(p.required_chunks,0) AS policy_chunks FROM ndr.brands b LEFT JOIN ndr.brand_config c ON c.brand_id=b.id LEFT JOIN ndr.brand_policy_index_state p ON p.brand_id=b.id ORDER BY b.name");
    }
    public Map<String,Object> brand(UUID id,JsonNode body){
        String tone=body.path("tone").asText("friendly");
        if(!Set.of("friendly","formal","concise").contains(tone)||!body.path("languages").isArray()||!body.path("allowed_actions").isArray())throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        for(JsonNode x:body.path("languages"))if(!Set.of("en","hi","hinglish","ta").contains(x.asText()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        for(JsonNode x:body.path("allowed_actions"))if(!Set.of("reattempt","address","payment-mode","rto","opt-out").contains(x.asText()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        db.update("INSERT INTO ndr.brand_config(brand_id,tone,languages,allowed_actions) VALUES (?,?,CAST(? AS JSONB),CAST(? AS JSONB)) ON CONFLICT(brand_id) DO UPDATE SET tone=excluded.tone,languages=excluded.languages,allowed_actions=excluded.allowed_actions,updated_at=now()",id,tone,body.path("languages").toString(),body.path("allowed_actions").toString());return Map.of("saved",true);
    }
}
