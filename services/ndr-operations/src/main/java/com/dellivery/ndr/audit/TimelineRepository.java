package com.dellivery.ndr.audit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
public final class TimelineRepository {
    private final JdbcTemplate db;private final ObjectMapper json;
    public TimelineRepository(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    public void add(UUID caseId,String kind,Object detail){
        db.update("INSERT INTO ndr.timeline(case_id,kind,detail) VALUES (?,?,CAST(? AS JSONB))",caseId,kind,json.writeValueAsString(detail));
    }
    public List<Map<String,Object>> list(UUID caseId){
        return db.queryForList("SELECT kind,detail::text AS detail,created_at FROM ndr.timeline WHERE case_id=? ORDER BY id",caseId);
    }
}
