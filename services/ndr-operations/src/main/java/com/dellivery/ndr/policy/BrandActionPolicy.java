package com.dellivery.ndr.policy;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.*;
public final class BrandActionPolicy {
    private final JdbcTemplate db;private final ObjectMapper json;
    public BrandActionPolicy(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    public boolean allowed(UUID brand,String action){
        if(action.equals("opt-out"))return true;
        var cfg=db.queryForList("SELECT allowed_actions::text AS actions FROM ndr.brand_config WHERE brand_id=?",brand);
        if(cfg.isEmpty())return true;
        for(JsonNode a:json.readTree(Objects.toString(cfg.getFirst().get("actions"),"")))if(a.asText().equals(action))return true;
        return false;
    }
}
