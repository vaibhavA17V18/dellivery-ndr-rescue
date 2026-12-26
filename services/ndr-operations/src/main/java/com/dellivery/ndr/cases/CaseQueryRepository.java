package com.dellivery.ndr.cases;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
public final class CaseQueryRepository {
    private final JdbcTemplate db;
    public CaseQueryRepository(JdbcTemplate db){this.db=db;}
    public List<Map<String,Object>> list(String status,String reason,int page) {
        return db.queryForList("""
            SELECT c.id,c.reason_code,c.attempt_no,c.attempted_at,c.status,s.awb,b.name AS brand,v.id AS conversation_id,v.outcome,v.mode
            FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.brands b ON b.id=s.brand_id
            LEFT JOIN ndr.conversations v ON v.case_id=c.id WHERE (?='' OR c.status=?) AND (?='' OR c.reason_code=?)
            ORDER BY CASE WHEN c.attempted_at<=now()-interval '30 minutes' THEN 3 WHEN c.attempted_at<=now()-interval '25 minutes' THEN 2 ELSE 1 END DESC,c.attempt_no DESC,c.attempted_at ASC LIMIT 100 OFFSET ?
            """,status,status,reason,reason,Math.min(10000,Math.max(0,page))*100);
    }
}
