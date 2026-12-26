package com.dellivery.ndr.metrics;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
public final class OpsMetricsRepository {
    private final JdbcTemplate db;
    public OpsMetricsRepository(JdbcTemplate db){this.db=db;}
    public Map<String,Object> summary() {
        return db.queryForMap("""
            SELECT (SELECT count(*) FROM ndr.cases) AS cases,
            count(*) FILTER(WHERE EXISTS(SELECT 1 FROM ndr.messages m WHERE m.conversation_id=v.id AND m.actor IN ('AGENT','HUMAN'))) AS contacted,
            count(*) FILTER(WHERE v.resolved_at IS NOT NULL) AS resolved,
            count(*) FILTER(WHERE v.outcome IN ('reattempt','address_update')) AS rescue_actions,
            coalesce(round(100.0*count(*) FILTER(WHERE v.outcome IN ('reattempt','address_update'))/nullif(count(*) FILTER(WHERE EXISTS(SELECT 1 FROM ndr.messages m WHERE m.conversation_id=v.id AND m.actor IN ('AGENT','HUMAN'))),0),2),0) AS rescue_percent,
            coalesce(round(avg(extract(epoch FROM(v.resolved_at-v.contacted_at))/60)::numeric,2),0) AS avg_minutes
            FROM ndr.conversations v
            """);
    }
}
