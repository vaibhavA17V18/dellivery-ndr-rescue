package com.dellivery.ndr.takeover;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
public final class OperatorControl {
    private final JdbcTemplate db;
    public OperatorControl(JdbcTemplate db){this.db=db;}
    public boolean paused(UUID id){
      return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.operator_control WHERE conversation_id=? AND paused)",Boolean.class,id));
    }
}
