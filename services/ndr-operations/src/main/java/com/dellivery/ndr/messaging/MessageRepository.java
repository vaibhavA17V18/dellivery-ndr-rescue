package com.dellivery.ndr.messaging;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
public final class MessageRepository {
    private final JdbcTemplate db;
    public MessageRepository(JdbcTemplate db){this.db=db;}
    public void add(UUID id,String actor,String text){db.update("INSERT INTO ndr.messages(conversation_id,actor,text) VALUES (?,?,?)",id,actor,text);}
}
