package com.dellivery.ndr.conversation;

import com.dellivery.ndr.repository.NdrInboxRepository;
import com.dellivery.ndr.dto.CustomerTurn;
import com.dellivery.ndr.entity.ConversationMode;
import com.dellivery.ndr.events.EventEnvelope;
import com.dellivery.ndr.config.InternalHttpClient;
import com.dellivery.ndr.security.AccessPolicy;
import com.dellivery.ndr.audit.TimelineRepository;
import com.dellivery.ndr.messaging.MessageRepository;
import com.dellivery.ndr.cases.CaseQueryRepository;
import com.dellivery.ndr.metrics.OpsMetricsRepository;
import com.dellivery.ndr.policy.BrandActionPolicy;
import com.dellivery.ndr.brand.BrandConfigurationService;
import com.dellivery.ndr.takeover.OperatorControl;
import com.dellivery.ndr.takeover.ConversationSafety;
import com.dellivery.ndr.actions.ActionIdentity;
import com.dellivery.ndr.actions.CustomerApproval;
import com.dellivery.ndr.actions.ConfirmationButton;
import com.dellivery.ndr.actions.ResolutionTools;
import com.dellivery.ndr.shipment.DeliverySlot;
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
import com.dellivery.ndr.takeover.WriteRecoveryPolicy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@org.springframework.stereotype.Service
public class ConversationService {
    private final JdbcTemplate db; private final ObjectMapper json; private final TimelineRepository audit; private final MessageRepository messages;
    private final NdrInboxRepository inbox; private final RecoveryCaseProcessor processor;
    private final RestClient tms,ai; private final String internal,ops; private final boolean eval;
    private final int reminderMinutes,voiceMinutes;
    @Value("${ANOMALY_AUTO_ENABLED:true}") private boolean anomalyAutoEnabled;
    @Value("${META_AUTO_ENABLED:false}") private boolean metaAutoEnabled;
    private final ChannelService channels;
    private final String metaVerify,metaSecret;
    private static final ZoneId IST=ZoneId.of("Asia/Kolkata");
    public ConversationService(JdbcTemplate db,ObjectMapper json,NdrInboxRepository inbox,RecoveryCaseProcessor processor,
        @Value("${internal.service.token}")String internal,@Value("${app.ops-token}")String ops,
        @Value("${app.eval-enabled:false}")boolean eval,@Value("${app.tms-url}")String tmsUrl,@Value("${app.ai-url}")String aiUrl,
        @Value("${app.reminder-minutes:20}")int reminderMinutes,@Value("${app.voice-minutes:30}")int voiceMinutes,
        ChannelService channels,@Value("${META_VERIFY_TOKEN:}")String metaVerify,@Value("${META_APP_SECRET:}")String metaSecret){
        this.db=db;this.json=json;this.audit=new TimelineRepository(db,json);this.messages=new MessageRepository(db);this.inbox=inbox;this.processor=processor;this.internal=internal;this.ops=ops;this.eval=eval;
        this.reminderMinutes=reminderMinutes;this.voiceMinutes=voiceMinutes;this.channels=channels;this.metaVerify=metaVerify;this.metaSecret=metaSecret;
        this.tms=client(tmsUrl,Duration.ofSeconds(150));this.ai=client(aiUrl,Duration.ofSeconds(25));
    }
    private RestClient client(String url,Duration timeout){return InternalHttpClient.create(url,internal,timeout);}
    private JsonNode post(RestClient c,String path,Object input){return c.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(input).retrieve().body(JsonNode.class);}
    private void requireOps(String token){AccessPolicy.requireOps(ops,token);}
    private void requireEval(){AccessPolicy.requireEval(eval);}
    private UUID uuid(Object object){return (UUID)object;}
    private String str(Map<String,Object> row,String key){return Objects.toString(row.get(key),"");}
    private Map<String,Object> row(UUID id,boolean lock){
        var list=db.queryForList("""
           SELECT v.*,v.state::text AS state_json,c.connection_id,c.reason_code,c.ndr_id,c.attempt_no,s.awb,s.brand_id,s.status AS shipment_status,s.payment_mode,
           cu.id AS customer_id,cu.opted_out,cu.preferred_language,ad.city,ad.pincode
           FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
           JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers cu ON cu.id=s.customer_id
           JOIN ndr.addresses ad ON ad.id=c.address_id WHERE v.id=?
           """+(lock?" FOR UPDATE OF v":""),id);
        if(list.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return list.getFirst();
    }
    private void message(UUID id,String actor,String text){messages.add(id,actor,text);}
    private void timeline(UUID caseId,String kind,Object detail){audit.add(caseId,kind,detail);}
    private void state(UUID id,ObjectNode data,String lang){db.update("UPDATE ndr.conversations SET state=CAST(? AS JSONB),language=? WHERE id=?",data.toString(),lang,id);}
    private Map<String,Object> answer(String text){return Map.of("messages",List.of(Map.of("text",text)));}
    private Map<String,Object> reply(UUID id,String text){
        var cfg=db.queryForList("SELECT bc.tone FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.brand_config bc ON bc.brand_id=s.brand_id WHERE v.id=?",id);
        if(!cfg.isEmpty()&&"formal".equals(cfg.getFirst().get("tone"))&&"en".equals(row(id,false).get("language"))&&!text.startsWith("Understood"))text="Dear customer, "+text;
        message(id,"AGENT",text);return answer(text);
    }
    private String defaultLang(String lang){return Set.of("hi","ta","hinglish","en").contains(lang)?lang:"en";}
    private Map<String,Object> start(JsonNode request,boolean evalRequest){
        String awb=request.path("awb").asText();
        if(!awb.matches("[A-Za-z0-9_-]{1,100}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String key=evalRequest?request.path("tms_api_key").asText():"";
        if(evalRequest&&key.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"TMS key required");
        JsonNode lookup;
        try{lookup=post(tms,"/internal/tms/lookup",Map.of("awb",awb,"tms_api_key",key));}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Shipment lookup failed");}
        JsonNode envelope=lookup.path("event"), shipment=lookup.path("shipment");
        EventEnvelope parsed=EventEnvelope.from(envelope);JsonNode raw=parsed.ndr();
        UUID eventId=parsed.eventId(), conn=parsed.connectionId();
        String ndrId=raw.path("ndr_id").asText();
        inbox.save(eventId,conn,ndrId,envelope);
        // Lock the inbox row to serialize against the normal background case processor.
        var event=db.queryForMap("SELECT event_id,connection_id,ndr_id,payload::text AS payload,attempt_count,status FROM ndr.inbox WHERE event_id=? FOR UPDATE",eventId);
        UUID caseId;
        if("PROCESSED".equals(event.get("status")))caseId=db.queryForObject("SELECT id FROM ndr.cases WHERE source_event_id=?",UUID.class,eventId);
        else caseId=processor.process(new NdrInboxRepository.InboxEvent(eventId,conn,ndrId,str(event,"payload"),((Number)event.get("attempt_count")).intValue()));
        String preferred=raw.path("customer").path("preferred_language").asText("").toLowerCase(Locale.ROOT);
        String pin=raw.path("address").path("pincode").asText("");
        // Pincode is only a tentative regional hint, not proof of language.
        String lang=Set.of("en","hi","hinglish","ta").contains(preferred)?preferred:
            (pin.matches("6[0-4][0-9]{4}")?"ta":pin.matches("(?:1[0-3]|2[0-8]|3[0-4]|4[5-8])[0-9]{4}")?"hi":"en");
        var initialConfig=db.queryForList("SELECT bc.languages::text AS languages FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.brand_config bc ON bc.brand_id=s.brand_id WHERE c.id=?",caseId);
        if(!initialConfig.isEmpty()){
            var permitted=json.readTree(str(initialConfig.getFirst(),"languages"));
            boolean found=false;for(JsonNode option:permitted)if(option.asText().equals(lang))found=true;
            if(!found&&permitted.isArray()&&!permitted.isEmpty())lang=defaultLang(permitted.get(0).asText());
        }
        boolean stopped=shipment.path("opted_out").asBoolean(false)||Boolean.TRUE.equals(db.queryForObject("""
            SELECT cu.opted_out FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers cu ON cu.id=s.customer_id WHERE c.id=?
            """,Boolean.class,caseId));
        if(stopped)db.update("UPDATE ndr.customers SET opted_out=true WHERE id=(SELECT s.customer_id FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id WHERE c.id=?)",caseId);
        ObjectNode initial=json.createObjectNode(); initial.put("external_status",shipment.path("status").asText());
        if("ADDRESS_ISSUE".equals(raw.path("reason_code").asText())){initial.put("intent","address");initial.put("expected_field","line1");}
        int added=db.update("INSERT INTO ndr.conversations(case_id,language,mode,state) VALUES (?,?,?,CAST(? AS JSONB)) ON CONFLICT(case_id) DO NOTHING",caseId,lang,stopped?"CLOSED":"AI",initial.toString());
        UUID id=db.queryForObject("SELECT id FROM ndr.conversations WHERE case_id=?",UUID.class,caseId);
        if(added==1){
            if(stopped){db.update("UPDATE ndr.conversations SET outcome='opt_out',resolved_at=now() WHERE id=?",id);db.update("UPDATE ndr.cases SET status='CLOSED',resolved_at=now() WHERE id=?",caseId);}
            else{
                var r=row(id,true);
                String anomalyMessage=prepareAnomaly(id,r,initial,lang);
                message(id,"AGENT",raw.path("brand").asText()+" — "+(anomalyMessage.isBlank()?ConversationText.start(raw.path("reason_code").asText(),lang):anomalyMessage)+" "+ConversationText.say(lang,"choose_language"));
                if(!anomalyMessage.isBlank()&&!evalRequest)notifyAnomalyOnce(id,r);
                db.update("UPDATE ndr.cases SET status='IN_PROGRESS' WHERE id=? AND status='OPEN'",caseId);
            }
            timeline(caseId,"CONVERSATION_STARTED",Map.of("opted_out",stopped));
            for(JsonNode eventNode:shipment.path("timeline"))timeline(caseId,"TMS_"+eventNode.path("event").asText("EVENT"),
                Map.of("at",eventNode.path("at").asText("")));
        }
        if(stopped){
            db.update("UPDATE ndr.conversations SET mode='CLOSED',outcome=coalesce(outcome,'opt_out'),resolved_at=coalesce(resolved_at,now()) WHERE id=?",id);
            db.update("UPDATE ndr.cases SET status='CLOSED',resolved_at=coalesce(resolved_at,now()) WHERE id=? AND status NOT IN ('RESOLVED','CLOSED')",caseId);
            return Map.of("conversation_id",id,"messages",List.of());
        }
        return Map.of("conversation_id",id,"messages",db.queryForList("SELECT text FROM ndr.messages WHERE conversation_id=? AND actor='AGENT' ORDER BY id DESC LIMIT 1",id));
    }
    @Transactional
    public Map<String,Object> evalStart(JsonNode body){requireEval();return start(body,true);}
    @Transactional
    public Map<String,Object> opsStart(String token,JsonNode body){requireOps(token);return start(body,false);}
    @Transactional
    public Map<String,Object> evalMessage(UUID id,JsonNode body){requireEval();return handle(id,CustomerTurn.from(body).text());}
    @Transactional
    public Map<String,Object> chat(UUID id,JsonNode body){
        var r=row(id,true);
        if(body.hasNonNull("confirmation_revision")&&!explicitStop(body.path("text").asText())){
            JsonNode draft=json.readTree(str(r,"state_json"));
            if(!body.path("confirmation_revision").asText().equals(confirmationRevision(r,draft)))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Proposal changed. Review the current confirmation.");
        }
        return handle(id,CustomerTurn.from(body).text());
    }
    private String confirmationRevision(Map<String,Object> r,JsonNode draft){
        if("CLOSED".equals(r.get("mode"))||draft.hasNonNull("pending_action_id"))return "";
        if("HUMAN".equals(r.get("mode"))&&draft.hasNonNull("human_proposal"))
            return draft.path("human_proposal").path("revision").asText("");
        if("AI".equals(r.get("mode"))&&draft.path("anomaly_pending").asBoolean(false))return "anomaly";
        if("AI".equals(r.get("mode"))&&draft.hasNonNull("awaiting_confirmation")){
            String basis=draft.path("awaiting_confirmation").asText()+"|"+draft.path("date").asText()+"|"+draft.path("slot").asText()+"|"+draft.path("line1").asText()+"|"+draft.path("landmark").asText()+"|"+draft.path("city").asText()+"|"+draft.path("pincode").asText();
            return draft.path("confirmation_revision").asText(UUID.nameUUIDFromBytes(basis.getBytes(StandardCharsets.UTF_8)).toString());
        }
        return "";
    }
    public Map<String,Object> chatHistory(UUID id){
        var r=row(id,false);JsonNode draft=json.readTree(str(r,"state_json"));
        String confirmation="";
        if("AI".equals(r.get("mode"))&&!draft.hasNonNull("pending_action_id"))
            confirmation=draft.path("anomaly_pending").asBoolean(false)?"anomaly":draft.path("awaiting_confirmation").asText("");
        if("HUMAN".equals(r.get("mode"))&&draft.hasNonNull("human_proposal"))confirmation="human";
        boolean writePending="HUMAN".equals(r.get("mode"))&&unresolved(id);
        return Map.of("mode",r.get("mode"),"language",r.get("language"),"confirmation",confirmation,"confirmation_revision",confirmation.isEmpty()?"":confirmationRevision(r,draft),"write_pending",writePending,"outcome",str(r,"outcome"),"messages",db.queryForList("SELECT actor,text,created_at FROM ndr.messages WHERE conversation_id=? AND actor<>'SYSTEM' ORDER BY id",id));
    }
    private void close(UUID id,UUID caseId,String outcome,boolean rescued){
        db.update("UPDATE ndr.conversations SET mode='CLOSED',outcome=?,resolved_at=now() WHERE id=?",outcome,id);
        db.update("UPDATE ndr.cases SET status=?,resolved_at=now() WHERE id=?",rescued?"RESOLVED":"CLOSED",caseId);
        timeline(caseId,"CONVERSATION_CLOSED",Map.of("outcome",outcome));
    }
    private boolean allowed(UUID brand,String action){return new BrandActionPolicy(db,json).allowed(brand,action);}
    private boolean unresolved(UUID id){
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.actions WHERE conversation_id=? AND action_type<>'opt-out' AND status IN ('UNKNOWN','PENDING'))",Boolean.class,id));
    }
    // Called only while the conversation row is locked by the current transaction.
    private Map<String,Object> handoff(UUID id,UUID caseId,String lang,String reason){
        db.update("UPDATE ndr.conversations SET mode='HUMAN',language=? WHERE id=?",lang,id);
        db.update("UPDATE ndr.cases SET status='HUMAN_REVIEW' WHERE id=? AND status NOT IN ('RESOLVED','CLOSED')",caseId);
        db.update("INSERT INTO ndr.operator_control(conversation_id,paused) VALUES (?,true) ON CONFLICT(conversation_id) DO UPDATE SET paused=true,updated_at=now()",id);
        timeline(caseId,"HUMAN_HANDOFF",Map.of("reason",reason));
        return reply(id,ConversationText.say(lang,reason.equals("TMS_WRITE_UNCONFIRMED")?"handoff_pending":"human"));
    }
    private Map<String,Object> clarifyOrHandoff(UUID id,UUID caseId,String lang,ObjectNode state,String key,String reason){
        int count=state.path("clarification_count").asInt(0)+1;
        state.put("clarification_count",count);
        state(id,state,lang);
        return stalledReply(id,caseId,lang,state,count,contextualQuestion(state,lang,key),reason);
    }
    private Map<String,Object> stalledReply(UUID id,UUID caseId,String lang,ObjectNode state,int count,String next,String reason){
        boolean unhappy=state.path("customer_unhappy").asBoolean(false);
        boolean offered=state.path("guidance_offered").asBoolean(false);
        if(RecoveryGuidance.shouldEscalate(count,unhappy,offered))return handoff(id,caseId,lang,reason);
        if(RecoveryGuidance.offerGuidance(count,unhappy)){
            state.put("guidance_offered",true);state(id,state,lang);
            return reply(id,ConversationText.say(lang,"acknowledge_difficulty")+" "+next+" "+ConversationText.say(lang,"offer_human_if_needed"));
        }
        return reply(id,next);
    }
    private Map<String,Object> saveQuestion(UUID id,ObjectNode state,String lang,String key){
        state(id,state,lang);return reply(id,contextualQuestion(state,lang,key));
    }
    private String contextualQuestion(ObjectNode state,String lang,String key){
        String known=ConversationDraft.addressSummary(state);
        if(!state.path("intent").asText("").equals("address")||known.isBlank())return ConversationText.say(lang,key);
        return ConversationText.say(lang,"draft_known")+known+". "+ConversationText.say(lang,key);
    }
    private String nextQuestion(ObjectNode state){
        return switch(state.path("expected_field").asText("")){
            case "line1"->"ask_line";case "landmark"->"ask_landmark";case "city"->"ask_city";
            case "pincode"->"ask_pin";case "slot"->"ask_time_only";case "date"->"ask_day_only";default->"clarify_action";
        };
    }
    private boolean explicitStop(String text){
        String value=text.strip();
        return value.matches("(?iu)^(?:please\\s+)?(?:stop|unsubscribe|opt[ -]?out)[.! ]*$|^(?:please\\s+)?stop\\s+(?:contacting|messaging|texting|calling)(?:\\s+me)?[.! ]*$|^(?:please\\s+)?(?:do not|don't|dont)\\s+(?:contact|message|text|call)\\s+me(?:\\s+again)?[.! ]*$")
            ||value.matches("(?iu)^.*(?:मैसेज बंद|संदेश बंद|दोबारा मैसेज मत|dobara message mat|message mat karo|இனி செய்தி அனுப்பாதீர்கள்|நிறுத்து).*$");
    }
    private Map<String,Object> handle(UUID id,String text){
        if(text.isBlank()||text.length()>2000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var r=row(id,true);UUID caseId=uuid(r.get("case_id"));String lang=str(r,"language");
        String mode=str(r,"mode");
        ObjectNode state=(ObjectNode)json.readTree(str(r,"state_json"));
        boolean stop=explicitStop(text);
        if(Boolean.TRUE.equals(r.get("opted_out"))||(!stop&&"CLOSED".equals(mode)))return Map.of("messages",List.of());
        message(id,"CUSTOMER",text);db.update("UPDATE ndr.conversations SET last_customer_at=now() WHERE id=?",id);
        timeline(caseId,"CUSTOMER_MESSAGE",Map.of());
        if(stop){
            db.update("UPDATE ndr.customers SET opted_out=true WHERE id=?",r.get("customer_id"));
            var result=doWrite(id,r,"opt-out",json.createObjectNode());
            close(id,caseId,"opt_out",false);
            if(!result.path("success").asBoolean(false))timeline(caseId,"OPT_OUT_WRITE_PENDING",Map.of());
            return reply(id,ConversationText.say(lang,"stop"));
        }
        if("HUMAN".equals(mode))return handleHumanApproval(id,r,state,text,lang);
        if(!ConversationMode.valueOf(mode).acceptsAutomaticReplies()||paused(id))return Map.of("messages",List.of());
        if(state.path("anomaly_pending").asBoolean(false)){
            String approval=CustomerApproval.classify(text);
            if(approval.equals("yes")){
                state.remove("anomaly_pending");state.put("anomaly_confirmed",true);state(id,state,lang);
                timeline(caseId,"ANOMALY_CUSTOMER_CONFIRMED",Map.of());
                return reply(id,ConversationText.say(lang,"anomaly_accepted"));
            }
            if(approval.equals("no")){
                state.remove("anomaly_pending");state(id,state,lang);
                return handoff(id,caseId,lang,"ANOMALY_CUSTOMER_DISPUTED");
            }
            return reply(id,ConversationText.say(lang,"anomaly_prompt"));
        }
        boolean pending=state.hasNonNull("pending_action_id")&&unresolved(id);
        if(unresolved(id)&&!pending)return handoff(id,caseId,lang,"TMS_WRITE_UNCONFIRMED");
        JsonNode intent;
        try{
            var history=db.queryForList("SELECT actor,text FROM (SELECT id,actor,text FROM ndr.messages WHERE conversation_id=? AND actor IN ('CUSTOMER','AGENT') ORDER BY id DESC LIMIT 10) recent ORDER BY id",id);
            ObjectNode draft=json.createObjectNode();
            for(String f:List.of("intent","date","slot","line1","landmark","city","pincode","awaiting_confirmation","expected_field","address_choice","address_candidate","queued_schedule","editing","address_policy_denied","denied_action"))if(state.hasNonNull(f))draft.set(f,state.get(f));
            intent=post(ai,"/internal/interpret",Map.of("text",text,"today",LocalDate.now(IST).toString(),"language",lang,"brand_id",r.get("brand_id").toString(),"expected_field",state.path("expected_field").asText(""),"draft",draft,"history",history,"reason_code",str(r,"reason_code")));
        }
        catch(Exception e){
            if(pending)return reply(id,ConversationText.say(lang,"checking_update"));
            int failures=state.path("ai_failures").asInt(0)+1;state.put("ai_failures",failures);state(id,state,lang);
            if(failures>=3)return handoff(id,caseId,lang,"AI_UNAVAILABLE");
            return reply(id,ConversationText.say(lang,"technical_retry"));
        }
        state.remove("ai_failures");
        String kind=intent.path("intent").asText("unknown");
        state.put("customer_unhappy",RecoveryGuidance.frustrated(text,intent.path("customer_frustrated").asBoolean(false)));
        String requested=defaultLang(intent.path("language").asText(lang));
        var configs=db.queryForList("SELECT languages::text AS languages FROM ndr.brand_config WHERE brand_id=?",r.get("brand_id"));
        List<String> permitted=new ArrayList<>(List.of("en","hi","hinglish","ta"));
        if(!configs.isEmpty()){permitted.clear();for(JsonNode option:json.readTree(str(configs.getFirst(),"languages")))permitted.add(option.asText());}
        if(permitted.contains(requested))lang=requested;
        else if(kind.equals("language_choice")){
            state(id,state,lang);return reply(id,ConversationText.say(lang,"language_unavailable")+String.join(", ",permitted));
        }
        if(paused(id))return Map.of("messages",List.of());
        if(kind.equals("stop")){
            db.update("UPDATE ndr.customers SET opted_out=true WHERE id=?",r.get("customer_id"));
            doWrite(id,r,"opt-out",json.createObjectNode());
            close(id,caseId,"opt_out",false);return reply(id,ConversationText.say(lang,"stop"));
        }
        if(kind.equals("language_choice")){
            state.put("clarification_count",0);state(id,state,lang);
            return reply(id,ConversationText.say(lang,"language_changed")+" "+(pending?ConversationText.say(lang,"checking_update"):currentPrompt(state,lang)));
        }
        if(kind.equals("security_redirect")){timeline(caseId,"PROMPT_INJECTION_BLOCKED",Map.of());state(id,state,lang);return reply(id,ConversationText.say(lang,"injection_blocked"));}
        if(kind.equals("help"))return handoff(id,caseId,lang,"CUSTOMER_NEEDS_HUMAN");
        if(pending){state(id,state,lang);return reply(id,ConversationText.say(lang,"checking_update"));}
        if(kind.equals("quantity_issue"))return handoff(id,caseId,lang,"UNSUPPORTED_ORDER_CHANGE");
        timeline(caseId,"INTENT",Map.of("intent",kind,"policy_refs",intent.path("policy_refs"),"nlu_source",intent.path("nlu_source").asText("local")));
        ObjectNode priorDraft=state.deepCopy();
        // A yes to an offered alternative starts a fresh proposal, never a mutation.
        if(state.path("address_policy_denied").asBoolean(false)&&kind.equals("confirm")&&CustomerApproval.classify(text).equals("yes")){
            String suggested=state.path("suggested_kind").asText("");
            if(Set.of("schedule","address","refuse").contains(suggested)){
                ObjectNode selected=json.createObjectNode().put("intent",suggested);
                if(suggested.equals("schedule")){
                    selected.put("date",state.path("suggested_date").asText(""));
                    selected.put("slot",state.path("suggested_slot").asText(""));
                    selected.put("existing_address_only",true);
                }
                kind=suggested;intent=selected;
            }
        }
        if(ConversationDraft.addressRecoveryTurn(state,kind))
            return policyAlternative(id,r,lang,state,state.path("denied_action").asText("address"),false);
        // Multiple requested details are a durable draft, not competing one-shot intents.
        boolean progress=false;
        boolean wasChoosingAddress=state.path("address_choice").asBoolean(false);
        boolean newAddress=intent.path("explicit_address_change").asBoolean(false);
        boolean existingAddress=intent.path("existing_address_only").asBoolean(false);
        boolean discardAddress=false;
        if(kind.equals("combined")){
            for(String f:List.of("date","slot","line1","landmark","city","pincode")){
                if(!intent.path(f).isTextual())continue;
                String value=intent.path(f).asText().strip();
                if(Set.of("line1","landmark","city","pincode").contains(f)&&!ConversationSafety.validAddress(f,value))continue;
                state.put(f,value);
            }
            String candidate=intent.path("address_candidate").asText("").strip();
            if(ConversationSafety.validAddress("line1",candidate)){
                boolean changed=!candidate.equals(state.path("address_candidate").asText(""));
                if(changed){
                    if(!intent.hasNonNull("city"))state.remove("city");
                    if(!intent.hasNonNull("landmark"))state.remove("landmark");
                }
                state.put("address_candidate",candidate);
                String currentCity=str(r,"city").strip();
                // Only infer a city when the literal supplied suffix matches the recorded city.
                // Otherwise preserve the literal address and ask the customer for the city.
                if(!currentCity.isEmpty()&&candidate.toLowerCase(Locale.ROOT).endsWith(" "+currentCity.toLowerCase(Locale.ROOT))){
                    String line=candidate.substring(0,candidate.length()-currentCity.length()).strip();
                    if(ConversationSafety.validAddress("line1",line)){state.put("line1",line);state.put("city",currentCity);}
                }else if(!intent.hasNonNull("line1"))state.put("line1",candidate);
            }
            state.remove("awaiting_confirmation");state.remove("expected_field");
            if(newAddress&&!existingAddress){
                state.put("clarification_count",0);
                state.remove("address_choice");state.put("queued_schedule",true);state.put("intent","address");kind="address";progress=true;
            }else if(existingAddress&&!newAddress){
                kind="schedule";state.put("address_choice",true);
            }else{
                state.put("intent","combined");state.put("address_choice",true);
                if(wasChoosingAddress)return clarifyCombinedOrHandoff(id,caseId,lang,state);
                state.put("clarification_count",0);state(id,state,lang);return reply(id,combinedPrompt(state,lang));
            }
        }
        if(state.path("address_choice").asBoolean(false)){
            if(!existingAddress&&(kind.equals("address")||newAddress&&Set.of("schedule","unknown","clarify","followup").contains(kind))){
                state.remove("address_choice");state.put("queued_schedule",true);state.put("intent","address");kind="address";
                state.remove("expected_field");state.put("clarification_count",0);progress=true;
            }else if(existingAddress&&!newAddress&&Set.of("schedule","address","unknown","clarify","followup").contains(kind)){
                state.remove("address_choice");state.remove("queued_schedule");state.put("intent","schedule");state.put("semantic_proposal",true);kind="schedule";
                for(String f:List.of("line1","landmark","city","pincode","address_candidate","expected_field"))state.remove(f);
                discardAddress=true;progress=true;
            }else if(Set.of("confirm","deny","followup","unknown","clarify","field_invalid","schedule","address").contains(kind)){
                // A new day/time alone does not choose a destination, nor does a bare yes/no.
                for(String f:List.of("date","slot"))if(intent.path(f).isTextual())state.put(f,intent.path(f).asText());
                return clarifyCombinedOrHandoff(id,caseId,lang,state);
            }
        }
        if(state.path("queued_schedule").asBoolean(false)&&kind.equals("schedule")&&intent.path("existing_address_only").asBoolean(false)){
            state.remove("queued_schedule");state.put("intent","schedule");state.put("semantic_proposal",true);
            for(String f:List.of("line1","landmark","city","pincode","address_candidate","expected_field","awaiting_confirmation"))state.remove(f);
            progress=true;
        }
        if(state.path("queued_schedule").asBoolean(false)&&kind.equals("schedule")){
            // While collecting the address, retain a new requested day/time; do not drop the address.
            for(String f:List.of("date","slot"))if(intent.path(f).isTextual())state.put(f,intent.path(f).asText());
            state(id,state,lang);return reply(id,currentPrompt(state,lang));
        }
        // Address policy can be assessed without collecting any customer address fields.
        // The existing final gate still rechecks authorization immediately before a write.
        boolean addressRequest=kind.equals("address")
            ||state.path("intent").asText("").equals("address")&&Set.of("confirm","deny","unknown","clarify","followup","field_invalid","offtopic").contains(kind);
        if(addressRequest){
            String early=policyDecision(r,"address",json.createObjectNode());
            if(early.equals("deny"))return policyAlternative(id,r,lang,state,"address",true);
            if(!early.equals("allow")){
                state.remove("awaiting_confirmation");state.remove("confirmation_revision");state(id,state,lang);
                reply(id,ConversationText.say(lang,"policy_review"));
                return handoff(id,caseId,lang,"BRAND_POLICY_REVIEW");
            }
        }
        if(Set.of("schedule","address","prepaid","refuse").contains(kind)){
            String requestedAction=switch(kind){case "schedule"->"reattempt";case "prepaid"->"payment-mode";case "refuse"->"rto";default->"address";};
            if(!requestedAction.equals(state.path("denied_action").asText("")))clearPolicyAlternative(state);
            String previous=state.path("intent").asText("");
            if(!previous.isEmpty()&&!previous.equals(kind)){
                RecoveryGuidance.progress(state);
                for(String f:List.of("date","slot","line1","landmark","city","pincode","expected_field","awaiting_confirmation","semantic_proposal","confirm_address","address_choice","queued_schedule","address_candidate"))state.remove(f);
            }
            state.put("intent",kind);
        }
        if(kind.equals("address")&&intent.path("new_destination").asBoolean(false)&&intent.path("line1").isTextual()
            &&ConversationSafety.validAddress("line1",intent.path("line1").asText())
            &&!intent.path("line1").asText().equalsIgnoreCase(state.path("line1").asText(""))){
            for(String f:List.of("line1","landmark","city","pincode","address_candidate","awaiting_confirmation","confirmation_revision","expected_field"))state.remove(f);
        }
        if(Set.of("address","schedule","confirm").contains(kind)){
            for(String f:List.of("date","slot","line1","landmark","city","pincode")){
                if(!intent.path(f).isTextual())continue;
                if(discardAddress&&!Set.of("date","slot").contains(f))continue;
                String value=intent.path(f).asText().strip();
                if(Set.of("line1","landmark","city","pincode").contains(f)&&!ConversationSafety.validAddress(f,value))continue;
                if(!value.equals(state.path(f).asText(""))){
                    progress=true;state.remove("awaiting_confirmation");state.put(f,value);
                }
            }
        }
        if(progress)RecoveryGuidance.progress(state);
        if(intent.path("semantic_only").asBoolean(false))state.put("semantic_proposal",true);
        state(id,state,lang);
        if(kind.equals("refund"))return reply(id,ConversationText.say(lang,"refund"));
        if(kind.equals("followup")){
            int count=state.path("clarification_count").asInt(0)+1;
            state.put("clarification_count",count);state(id,state,lang);
            return stalledReply(id,caseId,lang,state,count,currentPrompt(state,lang),"REPEATED_CLARIFICATION");
        }
        if(kind.equals("offtopic"))return reply(id,ConversationText.say(lang,"redirect"));
        if(kind.equals("clarify")||kind.equals("unknown")||kind.equals("field_invalid")){
            if(state.path("intent").asText("").equals("schedule")){
                int count=state.path("clarification_count").asInt(0)+1;state.put("clarification_count",count);state(id,state,lang);
                return stalledReply(id,caseId,lang,state,count,currentPrompt(state,lang),"REPEATED_CLARIFICATION");
            }
            return clarifyOrHandoff(id,caseId,lang,state,nextQuestion(state),"REPEATED_CLARIFICATION");
        }
        if(kind.equals("abuse")){close(id,caseId,"close_politely",false);return reply(id,ConversationText.say(lang,"polite"));}
        if(kind.equals("deny")){
            String proposal=state.path("awaiting_confirmation").asText("");
            state.remove("awaiting_confirmation");state.put("clarification_count",0);state.put("editing",true);state(id,state,lang);
            return reply(id,ConversationText.say(lang,proposal.isBlank()?"choose_recovery":"edit_proposal"));
        }
        boolean customerConfirmed=kind.equals("confirm")&&CustomerApproval.classify(text).equals("yes")&&state.path("awaiting_confirmation").asText("").equals(state.path("intent").asText("none"));
        if(kind.equals("confirm")){
            if(customerConfirmed)kind=state.path("intent").asText(kind);
            else if(!state.path("expected_field").asText("").isEmpty())
                return saveQuestion(id,state,lang,nextQuestion(state));
            else if(state.path("intent").asText("").equals("address"))kind="address";
            else if(state.path("intent").asText("").equals("schedule"))kind="schedule";
            else{
                if(str(r,"reason_code").equals("ADDRESS_ISSUE")){
                    String early=policyDecision(r,"address",json.createObjectNode());
                    if(early.equals("deny"))return policyAlternative(id,r,lang,state,"address",true);
                    if(!early.equals("allow"))return handoff(id,caseId,lang,"BRAND_POLICY_REVIEW");
                    state.put("intent","address");state.put("expected_field","line1");
                }else{state.remove("expected_field");state.remove("intent");state(id,state,lang);return reply(id,ConversationText.say(lang,"choose_recovery"));}
                state(id,state,lang);return reply(id,ConversationText.say(lang,nextQuestion(state)));
            }
        }
        String action;ObjectNode payload=json.createObjectNode();
        switch(kind){
            case "schedule"->{
                String date=state.path("date").asText(),slot=state.path("slot").asText();
                if(!validDay(date)||!Set.of("morning","afternoon","evening").contains(slot)){
                    state.remove("awaiting_confirmation");state.put("expected_field",validDay(date)?"slot":"date");
                    int count=progress?0:state.path("clarification_count").asInt(0)+1;state.put("clarification_count",count);state(id,state,lang);
                    if(!progress)return stalledReply(id,caseId,lang,state,count,schedulePrompt(state,lang),"REPEATED_INVALID_SLOT");
                    return reply(id,schedulePrompt(state,lang));
                }
                action="reattempt";payload.put("date",date);payload.put("slot",slot);payload.put("note","Customer requested via NDR Rescue");
            }
            case "address"->{
                String pin=state.path("pincode").asText(),line=state.path("line1").asText(),landmark=state.path("landmark").asText(),city=state.path("city").asText();
                for(String f:List.of("line1","landmark","city","pincode")){
                    if(!ConversationSafety.validAddress(f,state.path(f).asText(""))){
                        boolean hadInvalid=state.has(f);
                        state.remove(f);state.remove("awaiting_confirmation");
                        boolean repeated=f.equals(state.path("expected_field").asText(""));
                        state.put("expected_field",f);
                        String question=nextQuestion(state);
                        if(hadInvalid||(repeated&&!progress))
                            return clarifyOrHandoff(id,caseId,lang,state,question,"REPEATED_INVALID_ADDRESS");
                        return saveQuestion(id,state,lang,question);
                    }
                }
                // Always show the exact proposed address before any external mutation.
                state.remove("expected_field");
                action="address";payload.put("line1",line);payload.put("landmark",landmark);payload.put("city",city);payload.put("pincode",pin);
            }
            case "prepaid"->{action="payment-mode";payload.put("mode","prepaid");}
            case "refuse"->{action="rto";payload.put("reason","Customer explicitly declined or denied order");}
            default->{return clarifyOrHandoff(id,caseId,lang,state,nextQuestion(state),"REPEATED_CLARIFICATION");}
        }
        try{payload=ResolutionTools.payload(json,action,payload,LocalDate.now(IST));}
        catch(IllegalArgumentException e){state.remove("awaiting_confirmation");state(id,state,lang);return reply(id,ConversationText.say(lang,"proposal_withdrawn"));}
        String decision=policyDecision(r,action,payload);
        if(!decision.equals("allow")){
            state.remove("awaiting_confirmation");state(id,state,lang);
            if(decision.equals("deny")){
                if(action.equals("address"))return policyAlternative(id,r,lang,state,action,true);
                ObjectNode restored=ConversationDraft.resumeAfterDenied(priorDraft,kind);
                if(restored!=null){
                    state(id,restored,lang);
                    timeline(caseId,"DRAFT_RESUMED",Map.of("intent",restored.path("intent").asText()));
                    String next=restored.path("intent").asText().equals("address")&&restored.path("expected_field").asText("").isBlank()?contextualQuestion(restored,lang,"edit_proposal"):currentPrompt(restored,lang);
                    return reply(id,ConversationText.say(lang,"policy_denied")+" "+next);
                }
                return policyAlternative(id,r,lang,state,action,true);
            }
            reply(id,ConversationText.say(lang,"policy_review"));
            return handoff(id,caseId,lang,"BRAND_POLICY_REVIEW");
        }
        clearPolicyAlternative(state);
        if(!customerConfirmed){
            state.put("awaiting_confirmation",kind);state.put("confirmation_revision",UUID.randomUUID().toString());state.remove("expected_field");state.remove("editing");state(id,state,lang);
            return reply(id,proposalText(action,payload,lang));
        }
        if(paused(id))return Map.of("messages",List.of());
        if(unresolved(id))return handoff(id,caseId,lang,"TMS_WRITE_UNCONFIRMED");
        UUID actionId=ActionIdentity.forPayload(id,action,payload.toString());
        JsonNode result=doWrite(id,r,action,payload);
        return finishWrite(id,r,lang,state,actionId,action,payload,result,0);
    }
    private void clearPolicyAlternative(ObjectNode state){
        for(String f:List.of("address_policy_denied","address_policy_followups","denied_action","suggested_kind","suggested_date","suggested_slot"))state.remove(f);
    }
    private Map<String,Object> policyAlternative(UUID id,Map<String,Object> r,String lang,ObjectNode state,String deniedAction,boolean denied){
        UUID caseId=uuid(r.get("case_id"));
        boolean already=state.path("address_policy_denied").asBoolean(false);
        int followups=state.path("address_policy_followups").asInt(0)+(already?1:0);
        String preferredDate=state.path("date").asText(""),preferredSlot=state.path("slot").asText("");
        if(denied){
            ConversationDraft.rejectAddress(state);
            state.put("denied_action",deniedAction);
        }
        state.put("address_policy_followups",followups);state(id,state,lang);
        boolean unhappy=state.path("customer_unhappy").asBoolean(false);
        if(already&&(unhappy||followups>=2))return handoff(id,caseId,lang,"POLICY_ALTERNATIVES_EXHAUSTED");
        // Offer only a policy-checked alternative. A suggestion is not approval or a write.
        // Prefer an already requested valid slot; otherwise check one permitted future slot.
        String suggestion="";
        for(String f:List.of("suggested_kind","suggested_date","suggested_slot"))state.remove(f);
        if(!deniedAction.equals("reattempt")&&allowed(uuid(r.get("brand_id")),"reattempt")){
            LocalDate today=LocalDate.now(IST);
            LocalDate day=null;String slot=preferredSlot;
            try{LocalDate candidate=LocalDate.parse(preferredDate);if(DeliverySlot.valid(candidate,today,slot))day=candidate;}catch(Exception ignored){}
            if(day==null){
                slot="afternoon";
                for(int offset=1;offset<=3;offset++)if(DeliverySlot.valid(today.plusDays(offset),today,slot)){day=today.plusDays(offset);break;}
            }
            if(day!=null){
                ObjectNode proposed=json.createObjectNode().put("date",day.toString()).put("slot",slot);
                if(policyDecision(r,"reattempt",proposed).equals("allow")){
                    suggestion=ConversationText.say(lang,"suggest_original_slot")+day+" "+slot+".";
                    state.put("suggested_kind","schedule");state.put("suggested_date",day.toString());state.put("suggested_slot",slot);
                }
            }
        }
        if(suggestion.isBlank()&&!deniedAction.equals("address")&&str(r,"reason_code").equals("ADDRESS_ISSUE")
            &&policyDecision(r,"address",json.createObjectNode()).equals("allow")){
            suggestion=ConversationText.say(lang,"suggest_address");state.put("suggested_kind","address");
        }
        if(suggestion.isBlank()&&!deniedAction.equals("rto")&&policyDecision(r,"rto",json.createObjectNode()).equals("allow")){
            suggestion=ConversationText.say(lang,"suggest_return");state.put("suggested_kind","refuse");
        }
        String denial=ConversationText.say(lang,deniedAction.equals("address")?"address_policy_blocked":"policy_denied");
        if(suggestion.isBlank()){
            reply(id,denial+" "+ConversationText.say(lang,"no_verified_alternative"));
            return handoff(id,caseId,lang,"NO_VERIFIED_POLICY_ALTERNATIVE");
        }
        state(id,state,lang);
        timeline(caseId,"POLICY_ALTERNATIVE_OFFERED",Map.of("denied_action",deniedAction,"suggested_kind",state.path("suggested_kind").asText()));
        return reply(id,denial+" "+(unhappy?ConversationText.say(lang,"acknowledge_difficulty")+" ":"")+suggestion+" "+ConversationText.say(lang,"offer_human_if_needed"));
    }
    private Map<String,Object> clarifyCombinedOrHandoff(UUID id,UUID caseId,String lang,ObjectNode state){
        int count=state.path("clarification_count").asInt(0)+1;
        state.put("clarification_count",count);state(id,state,lang);
        return stalledReply(id,caseId,lang,state,count,combinedPrompt(state,lang),"REPEATED_ADDRESS_CHOICE");
    }
    private String combinedPrompt(ObjectNode state,String lang){
        String location=state.path("address_candidate").asText(state.path("line1").asText(""));
        String summary=String.join(" ",state.path("date").asText(""),state.path("slot").asText("")).strip();
        String pin=state.path("pincode").asText("");
        String msg=ConversationText.say(lang,"combined_choice")+" "+summary+" | "+location+" "+pin;
        if(state.hasNonNull("date")&&state.hasNonNull("slot")){
            try{if(!DeliverySlot.valid(LocalDate.parse(state.path("date").asText()),LocalDate.now(IST),state.path("slot").asText()))msg+=" "+ConversationText.say(lang,"slot_unavailable");}
            catch(Exception ignored){msg+=" "+ConversationText.say(lang,"slot_unavailable");}
        }
        return msg;
    }
    private boolean validDay(String value){
        try{return DeliverySlot.valid(LocalDate.parse(value),LocalDate.now(IST),"morning");}catch(Exception e){return false;}
    }
    private String schedulePrompt(ObjectNode draft,String lang){
        String date=draft.path("date").asText("");
        if(validDay(date))return ConversationText.say(lang,"date_noted")+date+". "+ConversationText.say(lang,"ask_time_only");
        LocalDate today=LocalDate.now(IST);List<String> choices=new ArrayList<>();
        for(int i=0;i<=3;i++){LocalDate d=today.plusDays(i);if(DeliverySlot.valid(d,today,"morning"))choices.add(d.toString());}
        String reason="day_unavailable";try{if(LocalDate.parse(date).getDayOfWeek()==DayOfWeek.SUNDAY)reason="no_sunday";}catch(Exception ignored){}
        String msg=date.isBlank()?"":(date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")?ConversationText.say(lang,reason)+date+". ":"");
        return msg+ConversationText.say(lang,"ask_day_only")+" "+String.join(", ",choices)+".";
    }
    private String currentPrompt(ObjectNode state,String lang){
        if(state.path("address_policy_denied").asBoolean(false))return ConversationText.say(lang,"offer_human_if_needed");
        if(state.path("address_choice").asBoolean(false))return combinedPrompt(state,lang);
        if(state.path("intent").asText("").equals("schedule")&&!state.hasNonNull("awaiting_confirmation"))return schedulePrompt(state,lang);
        return switch(state.path("awaiting_confirmation").asText("")){
            case "address" -> ConversationText.say(lang,"confirm_address")+String.join(", ",state.path("line1").asText(),state.path("landmark").asText(),state.path("city").asText(),state.path("pincode").asText());
            case "schedule" -> ConversationText.say(lang,"confirm_slot")+state.path("date").asText()+" "+state.path("slot").asText();
            case "prepaid" -> ConversationText.say(lang,"confirm_prepaid");
            case "refuse" -> ConversationText.say(lang,"confirm_rto");
            default -> contextualQuestion(state,lang,nextQuestion(state));
        };
    }
    private void clearPending(ObjectNode state){
        for(String f:List.of("pending_action_id","pending_action_rounds","pending_action_wait","pending_action_started","pending_action_channel"))state.remove(f);
    }
    private Map<String,Object> finishWrite(UUID id,Map<String,Object> r,String lang,ObjectNode state,UUID actionId,String action,JsonNode payload,JsonNode result,int round){
        UUID caseId=uuid(r.get("case_id"));
        if(result.path("success").asBoolean(false)){
            clearPending(state);state.remove("awaiting_confirmation");state(id,state,lang);
            String key=switch(action){case "reattempt"->"scheduled";case "address"->"address_done";case "payment-mode"->"prepaid_done";default->"rto_done";};
            String outcome=switch(action){case "reattempt"->"reattempt";case "address"->"address_update";case "payment-mode"->"prepaid";default->"rto";};
            String msg=ConversationText.say(lang,key);
            if(action.equals("reattempt")){
                msg+=payload.path("date").asText()+" "+payload.path("slot").asText();
                if(state.hasNonNull("completed_address_summary"))msg+=". "+ConversationText.say(lang,"address_done")+" "+state.path("completed_address_summary").asText();
            }
            if(action.equals("address"))msg+=" "+String.join(", ",payload.path("line1").asText(),payload.path("landmark").asText(),payload.path("city").asText(),payload.path("pincode").asText());
            if(action.equals("payment-mode")){
                String link=result.path("response").path("payment_link").asText("");
                if(link.startsWith("https://"))msg+=" "+link;
            }
            if(action.equals("address")&&state.path("queued_schedule").asBoolean(false)){
                // The first verified action must not close the conversation before the next action.
                state.put("completed_address_summary",String.join(", ",payload.path("line1").asText(),payload.path("landmark").asText(),payload.path("city").asText(),payload.path("pincode").asText()));
                state.remove("queued_schedule");state.remove("address_choice");state.remove("address_candidate");
                for(String field:List.of("line1","landmark","city","pincode","awaiting_confirmation","expected_field"))state.remove(field);
                state.put("intent","schedule");state.put("semantic_proposal",true);state.put("clarification_count",0);
                String date=state.path("date").asText(""),slot=state.path("slot").asText("");
                boolean valid=false;try{valid=DeliverySlot.valid(LocalDate.parse(date),LocalDate.now(IST),slot);}catch(Exception ignored){}
                if(valid){state.put("awaiting_confirmation","schedule");state.put("confirmation_revision",UUID.randomUUID().toString());}else state.put("expected_field","slot");
                state(id,state,lang);
                return reply(id,msg+" "+(valid?ConversationText.say(lang,"confirm_slot")+date+" "+slot:ConversationText.say(lang,"slot_unavailable")+" "+ConversationText.say(lang,"ask_slot")));
            }
            close(id,caseId,outcome,Set.of("reattempt","address_update").contains(outcome));
            return reply(id,msg+" "+ConversationText.say(lang,"resolution_closed"));
        }
        String status=result.path("status").asText("UNKNOWN");
        if(status.equals("INVALID_ADDRESS")){
            clearPending(state);state.remove("awaiting_confirmation");
            for(String field:List.of("line1","landmark","city","pincode"))state.remove(field);
            state.put("expected_field","line1");
            int failures=state.path("address_rejections").asInt(0)+1;state.put("address_rejections",failures);state(id,state,lang);
            if(ConversationSafety.shouldHandoff(failures))return handoff(id,caseId,lang,"REPEATED_INVALID_ADDRESS");
            return reply(id,ConversationText.say(lang,"address_rejected"));
        }
        if(status.equals("INVALID_PINCODE")){
            clearPending(state);state.remove("pincode");state.remove("awaiting_confirmation");state.remove("confirmation_revision");state.put("expected_field","pincode");state.put("editing",true);
            int failures=state.path("bad_pin_count").asInt(0)+1;state.put("bad_pin_count",failures);state(id,state,lang);
            if(ConversationSafety.shouldHandoff(failures))return handoff(id,caseId,lang,"REPEATED_INVALID_PINCODE");
            return reply(id,contextualQuestion(state,lang,"bad_pin"));
        }
        Instant now=Instant.now(), started;
        try{started=Instant.parse(state.path("pending_action_started").asText(""));}catch(Exception e){started=now;}
        if(status.equals("FAILED")||WriteRecoveryPolicy.expired(started,now)){
            clearPending(state);state(id,state,lang);
            return handoff(id,caseId,lang,status.equals("FAILED")?"TMS_WRITE_REJECTED":"TMS_WRITE_UNCONFIRMED");
        }
        // The original action and payload are durable. No additional customer confirmation or new idempotency key.
        state.put("pending_action_id",actionId.toString());state.put("pending_action_rounds",round+1);
        state.put("pending_action_started",started.toString());
        int wait=WriteRecoveryPolicy.delaySeconds(round,result.path("retry_after_seconds").asInt(30));
        state.put("pending_action_wait",wait);
        timeline(caseId,"TMS_RETRY_SCHEDULED",Map.of("action_id",actionId,"round",round+1,"wait_seconds",wait,"http_status",result.path("http_status").asInt(0)));
        state(id,state,lang);
        return round==0?reply(id,ConversationText.say(lang,"checking_update")):Map.of("messages",List.of());
    }
    private JsonNode doWrite(UUID id,Map<String,Object> r,String action,JsonNode payload){
        UUID actionId=ActionIdentity.forPayload(id,action,payload.toString());
        timeline(uuid(r.get("case_id")),"SHIPMENT_TOOL_CALL",Map.of("action",action,"action_id",actionId));
        db.update("INSERT INTO ndr.actions(id,conversation_id,action_type,payload,status) VALUES (?,?,?,CAST(? AS JSONB),'PENDING') ON CONFLICT(id) DO NOTHING",actionId,id,action,payload.toString());
        return executeWrite(actionId,r,action,payload,false);
    }
    private JsonNode executeWrite(UUID actionId,Map<String,Object> r,String action,JsonNode payload,boolean reconcileOnly){
        JsonNode result;
        try{result=post(tms,"/internal/tms/write",Map.of("connection_id",r.get("connection_id"),"action_id",actionId,"awb",r.get("awb"),"action",action,"payload",payload,"reconcile_only",reconcileOnly));}
        catch(Exception e){result=json.createObjectNode().put("success",false).put("status","UNKNOWN");}
        if(result==null)result=json.createObjectNode().put("success",false).put("status","UNKNOWN");
        boolean success=result.path("success").asBoolean(false);
        String status=success?"SUCCEEDED":Set.of("FAILED","INVALID_PINCODE","INVALID_ADDRESS").contains(result.path("status").asText())?"FAILED":"UNKNOWN";
        db.update("UPDATE ndr.actions SET status=?,updated_at=now() WHERE id=?",status,actionId);
        timeline(uuid(r.get("case_id")),success?"TMS_WRITE_CONFIRMED":"TMS_WRITE_UNCONFIRMED",Map.of("action",action,"action_id",actionId,"status",status,"http_status",result.path("http_status").asInt(0),"provider_status",result.path("status").asText("UNKNOWN"),"attempt_count",result.path("attempt_count").asInt(0)));
        if(success){
            UUID caseId=uuid(r.get("case_id"));
            if(action.equals("reattempt"))db.update("UPDATE ndr.shipments SET status='REATTEMPT_SCHEDULED' WHERE id=(SELECT shipment_id FROM ndr.cases WHERE id=?)",caseId);
            if(action.equals("rto"))db.update("UPDATE ndr.shipments SET status='RTO' WHERE id=(SELECT shipment_id FROM ndr.cases WHERE id=?)",caseId);
            if(action.equals("address"))db.update("UPDATE ndr.addresses SET line1=?,landmark=?,city=?,pincode=? WHERE id=(SELECT address_id FROM ndr.cases WHERE id=?)",payload.path("line1").asText(),payload.path("landmark").asText(),payload.path("city").asText(),payload.path("pincode").asText(),caseId);
            if(action.equals("payment-mode"))db.update("UPDATE ndr.shipments SET payment_mode='PREPAID_PENDING' WHERE id=(SELECT shipment_id FROM ndr.cases WHERE id=?)",caseId);
        }
        return result;
    }
    @Transactional
    public void recoverPendingWrite(){
        var due=db.queryForList("""
            SELECT v.id AS conversation_id,a.id AS action_id,a.action_type,a.payload::text AS payload
            FROM ndr.conversations v JOIN ndr.actions a ON a.conversation_id=v.id
            JOIN ndr.cases c ON c.id=v.case_id JOIN ndr.shipments s ON s.id=c.shipment_id
            JOIN ndr.customers cu ON cu.id=s.customer_id
            WHERE v.mode='AI' AND c.status='IN_PROGRESS' AND NOT cu.opted_out
            AND NOT EXISTS(SELECT 1 FROM ndr.operator_control oc WHERE oc.conversation_id=v.id AND oc.paused)
            AND a.status IN ('UNKNOWN','PENDING') AND v.state->>'pending_action_id'=a.id::text
            AND a.updated_at<=now()-(coalesce((v.state->>'pending_action_wait')::int,30)*interval '1 second')
            ORDER BY a.updated_at LIMIT 1 FOR UPDATE OF v SKIP LOCKED
            """);
        if(due.isEmpty())return;
        var job=due.getFirst();UUID id=uuid(job.get("conversation_id")),actionId=uuid(job.get("action_id"));
        var r=row(id,true);String lang=str(r,"language"),action=str(job,"action_type");ObjectNode state=(ObjectNode)json.readTree(str(r,"state_json"));
        if(!actionId.toString().equals(state.path("pending_action_id").asText())||paused(id))return;
        // Re-read current policy before repeating a write. Verification is safe even when policy is unavailable.
        JsonNode payload=json.readTree(str(job,"payload"));
        boolean reconcileOnly=!policyDecision(r,action,payload).equals("allow");
        if(action.equals("reattempt")&&!validDay(payload.path("date").asText()))reconcileOnly=true;
        JsonNode result=executeWrite(actionId,r,action,payload,reconcileOnly);
        boolean metaPending="meta".equals(state.path("pending_action_channel").asText(""));
        var response=finishWrite(id,r,lang,state,actionId,action,payload,result,state.path("pending_action_rounds").asInt(1));
        if(metaPending){
            var updated=row(id,false);
            String revision=confirmationRevision(updated,json.readTree(str(updated,"state_json")));
            JsonNode replies=json.valueToTree(response).path("messages");
            for(JsonNode reply:replies)sendHumanMeta(id,updated,reply.path("text").asText(),replies.size()==1?revision:"");
        }
    }
    public List<Map<String,Object>> cases(String token,String status,String reason,int page){requireOps(token);return new CaseQueryRepository(db).list(status,reason,page);}
    public Map<String,Object> handoffs(String token){
        requireOps(token);
        Long count=db.queryForObject("SELECT count(*) FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id WHERE v.mode='HUMAN' AND c.status='HUMAN_REVIEW'",Long.class);
        var items=db.queryForList("""
            SELECT c.id,c.status,c.reason_code,c.attempt_no,s.awb,b.name AS brand,v.id AS conversation_id,v.mode,
              COALESCE((SELECT detail->>'reason' FROM ndr.timeline WHERE case_id=c.id AND kind='HUMAN_HANDOFF' ORDER BY id DESC LIMIT 1),'OPERATOR_REVIEW') AS handoff_reason
            FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
            JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.brands b ON b.id=s.brand_id
            WHERE v.mode='HUMAN' AND c.status='HUMAN_REVIEW'
            ORDER BY v.last_customer_at DESC NULLS LAST LIMIT 50
            """);
        return Map.of("count",count,"items",items);
    }
    public Map<String,Object> metrics(String token){requireOps(token);return new OpsMetricsRepository(db).summary();}
    public List<Map<String,Object>> timeline(String token,UUID caseId){
        requireOps(token);return audit.list(caseId);
    }
    @Transactional
    public Map<String,Object> takeover(String token,UUID id,JsonNode body){
        requireOps(token);var r=row(id,true);
        if("CLOSED".equals(r.get("mode"))||Boolean.TRUE.equals(r.get("opted_out")))throw new ResponseStatusException(HttpStatus.CONFLICT);
        String mode=body.path("resume").asBoolean(false)?"AI":"HUMAN";
        if(mode.equals("AI")&&unresolved(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"Verify the unresolved TMS action before resuming AI");
        db.update("INSERT INTO ndr.operator_control(conversation_id,paused) VALUES (?,?) ON CONFLICT(conversation_id) DO UPDATE SET paused=excluded.paused,updated_at=now()",id,"HUMAN".equals(mode));
        if(db.update("UPDATE ndr.conversations SET mode=? WHERE id=? AND mode<>'CLOSED'",mode,id)==0)throw new ResponseStatusException(HttpStatus.CONFLICT);
        db.update("UPDATE ndr.cases SET status=? WHERE id=? AND status NOT IN ('RESOLVED','CLOSED')",mode.equals("AI")?"IN_PROGRESS":"HUMAN_REVIEW",r.get("case_id"));
        if(!mode.equals(str(r,"mode"))){
            ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
            draft.remove("human_proposal");draft.remove("awaiting_confirmation");
            draft.put("clarification_count",0);state(id,draft,str(r,"language"));
        }
        timeline(uuid(r.get("case_id")),"OPERATOR_MODE",Map.of("mode",mode));return Map.of("mode",mode);
    }
    @Transactional
    public Map<String,Object> humanMessage(String token,UUID id,JsonNode body){
        requireOps(token);var r=row(id,true);String text=body.path("text").asText();
        if(!"HUMAN".equals(r.get("mode"))||Boolean.TRUE.equals(r.get("opted_out")))throw new ResponseStatusException(HttpStatus.CONFLICT);
        if(text.isBlank()||text.length()>2000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
        if(draft.hasNonNull("human_proposal")){
            draft.remove("human_proposal");state(id,draft,str(r,"language"));
            String withdrawn=ConversationText.say(str(r,"language"),"proposal_withdrawn");
            reply(id,withdrawn);sendHumanMeta(id,r,withdrawn);
        }
        message(id,"HUMAN",text);timeline(uuid(r.get("case_id")),"OPERATOR_MESSAGE",Map.of());sendHumanMeta(id,r,text);return answer(text);
    }
    // Both AI and operator use the same brand gate. A provider outage is never permission.
    private String policyDecision(Map<String,Object> r,String action,JsonNode payload){
        if(action.equals("opt-out"))return "allow";
        if(!allowed(uuid(r.get("brand_id")),action)){
            timeline(uuid(r.get("case_id")),"POLICY_DECISION",Map.of("action",action,"decision","deny","source","brand_config"));
            return "deny";
        }
        try{
            Map<String,Object> facts=new LinkedHashMap<>();
            facts.put("shipment_status",str(r,"shipment_status"));facts.put("payment_mode",str(r,"payment_mode"));
            facts.put("attempt_no",r.get("attempt_no"));
            if(action.equals("reattempt")){
                facts.put("slot",payload.path("slot").asText());
                try{facts.put("days_ahead",java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(IST),LocalDate.parse(payload.path("date").asText())));}catch(Exception e){return "review";}
            }
            JsonNode result=post(ai,"/internal/policy-decision",Map.of("action",action,"brand_id",r.get("brand_id").toString(),"facts",facts));
            String decision=result.path("decision").asText("review");
            var marker=db.queryForList("SELECT required_chunks,status FROM ndr.brand_policy_index_state WHERE brand_id=?",r.get("brand_id"));
            if(!marker.isEmpty()&&(!"READY".equals(marker.getFirst().get("status"))||result.path("chunk_count").asInt(-1)<((Number)marker.getFirst().get("required_chunks")).intValue()))decision="review";
            if(!Set.of("allow","deny","review").contains(decision))decision="review";
            timeline(uuid(r.get("case_id")),"POLICY_DECISION",Map.of("action",action,"decision",decision,"policy_refs",result.path("policy_refs")));
            return decision;
        }catch(Exception e){
            timeline(uuid(r.get("case_id")),"POLICY_DECISION",Map.of("action",action,"decision","review","source","unavailable"));
            return "review";
        }
    }
    private void requireHuman(Map<String,Object> r){
        if(!"HUMAN".equals(r.get("mode"))||Boolean.TRUE.equals(r.get("opted_out")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Human conversation required");
    }
    private String proposalText(String action,JsonNode payload,String lang){
        return switch(action){
            case "address"->ConversationText.say(lang,"confirm_address")+String.join(", ",payload.path("line1").asText(),payload.path("landmark").asText(),payload.path("city").asText(),payload.path("pincode").asText());
            case "reattempt"->ConversationText.say(lang,"confirm_slot")+payload.path("date").asText()+" "+payload.path("slot").asText();
            case "rto"->ConversationText.say(lang,"confirm_rto");
            case "payment-mode"->ConversationText.say(lang,"confirm_prepaid");
            default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }
    @Transactional
    public Map<String,Object> humanResolution(String token,UUID id,JsonNode body){
        requireOps(token);var r=row(id,true);requireHuman(r);
        if(unresolved(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"Verify existing TMS action first");
        String action=body.path("action").asText();
        ObjectNode payload;
        try{payload=ResolutionTools.payload(json,action,body.path("payload"),LocalDate.now(IST));}
        catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
        ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
        if(draft.hasNonNull("human_proposal"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Withdraw previous proposal via operator message before proposing again");
        String decision=policyDecision(r,action,payload);
        if(!decision.equals("allow")){
            String notice=ConversationText.say(str(r,"language"),decision.equals("deny")?"policy_denied":"policy_review");
            reply(id,notice);sendHumanMeta(id,r,notice);
            return Map.of("accepted",false,"decision",decision);
        }
        ObjectNode proposal=json.createObjectNode();proposal.put("action",action);proposal.put("revision",UUID.randomUUID().toString());proposal.set("payload",payload);
        proposal.put("keep_open",action.equals("address")&&body.path("keep_open").asBoolean(false));
        draft.remove("awaiting_confirmation");draft.remove("queued_schedule");draft.set("human_proposal",proposal);
        state(id,draft,str(r,"language"));
        timeline(uuid(r.get("case_id")),"HUMAN_PROPOSED_RESOLUTION",Map.of("action",action));
        String summary=proposalText(action,payload,str(r,"language"));
        message(id,"HUMAN",summary);
        // Web chat always receives the proposal. Meta free text only within the existing allowlist and active customer window.
        sendHumanMeta(id,r,summary,proposal.path("revision").asText());
        return Map.of("accepted",true,"messages",List.of(Map.of("text",summary)));
    }
    private void sendHumanMeta(UUID id,Map<String,Object> r,String text){sendHumanMeta(id,r,text,"");}
    private void sendHumanMeta(UUID id,Map<String,Object> r,String text,String revision){
        // A recent inbound Meta receipt must belong to this conversation. Without that evidence do not send free text.
        if(!Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind='META_CUSTOMER_MESSAGE' AND created_at>now()-interval '24 hours')
            """,Boolean.class,r.get("case_id"))))return;
        String phone=db.queryForObject("SELECT phone FROM ndr.customers WHERE id=?",String.class,r.get("customer_id"));
        boolean sent=revision.isBlank()?channels.meta(phone,text):channels.metaProposal(phone,text,id,revision);
        timeline(uuid(r.get("case_id")),sent?"META_REPLY_ACCEPTED":"META_REPLY_NOT_SENT",Map.of());
    }
    private Map<String,Object> handleHumanApproval(UUID id,Map<String,Object> r,ObjectNode draft,String text,String lang){
        if(!draft.hasNonNull("human_proposal"))return Map.of("messages",List.of());
        String approval=CustomerApproval.classify(text);JsonNode proposal=draft.path("human_proposal");
        if(!approval.equals("yes")){
            draft.remove("human_proposal");state(id,draft,lang);
            timeline(uuid(r.get("case_id")),"HUMAN_PROPOSAL_EDIT_REQUESTED",Map.of());
            return reply(id,ConversationText.say(lang,"edit_proposal"));
        }
        String action=proposal.path("action").asText();ObjectNode payload;
        try{payload=ResolutionTools.payload(json,action,proposal.path("payload"),LocalDate.now(IST));}
        catch(IllegalArgumentException e){
            draft.remove("human_proposal");state(id,draft,lang);return reply(id,ConversationText.say(lang,"proposal_withdrawn"));
        }
        if(unresolved(id))return reply(id,ConversationText.say(lang,"pending"));
        String decision=policyDecision(r,action,payload);
        if(!decision.equals("allow")){
            draft.remove("human_proposal");state(id,draft,lang);return reply(id,ConversationText.say(lang,decision.equals("deny")?"policy_denied":"policy_review"));
        }
        boolean keepOpen=proposal.path("keep_open").asBoolean(false);
        draft.remove("human_proposal");draft.put("human_keep_open",keepOpen);state(id,draft,lang);
        timeline(uuid(r.get("case_id")),"HUMAN_CUSTOMER_CONFIRMED",Map.of("action",action));
        return finishHumanWrite(id,r,draft,action,payload,doWrite(id,r,action,payload),lang);
    }
    private Map<String,Object> finishHumanWrite(UUID id,Map<String,Object> r,ObjectNode draft,String action,JsonNode payload,JsonNode result,String lang){
        if(!result.path("success").asBoolean(false)){
            state(id,draft,lang);
            return reply(id,ConversationText.say(lang,Set.of("FAILED","INVALID_PINCODE","INVALID_ADDRESS").contains(result.path("status").asText())?"human_write_failed":"pending"));
        }
        boolean keepOpen=(draft.path("human_keep_open").asBoolean(false)||draft.path("queued_schedule").asBoolean(false))&&action.equals("address");
        draft.remove("human_keep_open");draft.remove("human_proposal");draft.remove("queued_schedule");draft.remove("awaiting_confirmation");clearPending(draft);state(id,draft,lang);
        if(keepOpen)return reply(id,ConversationText.say(lang,"address_done")+" "+String.join(", ",payload.path("line1").asText(),payload.path("landmark").asText(),payload.path("city").asText(),payload.path("pincode").asText())+" "+ConversationText.say(lang,"human_continue"));
        return finishWrite(id,r,lang,draft,ActionIdentity.forPayload(id,action,payload.toString()),action,payload,result,0);
    }
    @Transactional
    public Map<String,Object> humanReconcile(String token,UUID id){
        requireOps(token);var r=row(id,true);requireHuman(r);
        var rows=db.queryForList("SELECT id,action_type,payload::text AS payload FROM ndr.actions WHERE conversation_id=? AND action_type<>'opt-out' AND status IN ('PENDING','UNKNOWN') ORDER BY created_at",id);
        if(rows.size()!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Exactly one unresolved action is required");
        var job=rows.getFirst();String action=str(job,"action_type");JsonNode payload=json.readTree(str(job,"payload"));
        ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
        // Only GET verification: never reissue an uncertain mutation from the review queue.
        JsonNode result=executeWrite(uuid(job.get("id")),r,action,payload,true);
        var response=finishHumanWrite(id,r,draft,action,payload,result,str(r,"language"));
        if(result.path("success").asBoolean(false))sendHumanMeta(id,r,((Map<?,?>)((List<?>)response.get("messages")).getFirst()).get("text").toString());
        return response;
    }
    public List<Map<String,Object>> brands(String token){requireOps(token);return new BrandConfigurationService(db).brands();}
    public Map<String,Object> brand(String token,UUID id,JsonNode body){requireOps(token);return new BrandConfigurationService(db).brand(id,body);}
    @Transactional
    public void reminders(){
        // Catch old AI conversations with unconfirmed external actions, even without a new message.
        for(var pending:db.queryForList("""
            SELECT v.id,v.case_id,v.language FROM ndr.conversations v
            WHERE v.mode='AI' AND NOT jsonb_exists(v.state,'pending_action_id') AND EXISTS(SELECT 1 FROM ndr.actions a WHERE a.conversation_id=v.id AND a.action_type<>'opt-out' AND a.status IN ('UNKNOWN','PENDING'))
            LIMIT 50 FOR UPDATE OF v SKIP LOCKED
            """)){
            handoff(uuid(pending.get("id")),uuid(pending.get("case_id")),str(pending,"language"),"TMS_WRITE_UNCONFIRMED");
        }
        for(var pending:db.queryForList("SELECT conversation_id FROM ndr.actions WHERE action_type='opt-out' AND status='UNKNOWN' AND updated_at<now()-interval '2 minutes' LIMIT 10")){
            UUID id=uuid(pending.get("conversation_id"));var r=row(id,true);doWrite(id,r,"opt-out",json.createObjectNode());
        }
        for(var r:db.queryForList("""
            SELECT v.id,v.case_id,v.language FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
            JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers cu ON cu.id=s.customer_id
            WHERE v.mode='AI' AND NOT EXISTS(SELECT 1 FROM ndr.operator_control oc WHERE oc.conversation_id=v.id AND oc.paused) AND NOT cu.opted_out AND v.last_customer_at IS NULL AND v.reminder_at IS NULL
              AND v.contacted_at<=now()-(?*interval '1 minute') LIMIT 50 FOR UPDATE OF v SKIP LOCKED
            """,reminderMinutes)){
            UUID id=uuid(r.get("id"));message(id,"AGENT",ConversationText.say(str(r,"language"),"reminder"));
            db.update("UPDATE ndr.conversations SET reminder_at=now() WHERE id=?",id);
            timeline(uuid(r.get("case_id")),"REMINDER",Map.of("channel","web"));
        }
        for(var r:db.queryForList("""
            SELECT v.id,v.case_id,cu.phone FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
            JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers cu ON cu.id=s.customer_id
            WHERE v.mode='AI' AND NOT EXISTS(SELECT 1 FROM ndr.operator_control oc WHERE oc.conversation_id=v.id AND oc.paused) AND NOT cu.opted_out AND v.last_customer_at IS NULL AND v.reminder_at IS NOT NULL
              AND v.voice_at IS NULL AND v.contacted_at<=now()-(?*interval '1 minute') LIMIT 20 FOR UPDATE OF v SKIP LOCKED
            """,voiceMinutes)){
            if(!channels.allowed(str(r,"phone")))continue;
            boolean sent=channels.voice(str(r,"phone"));
            db.update("UPDATE ndr.conversations SET voice_at=now() WHERE id=?",r.get("id"));
            timeline(uuid(r.get("case_id")),sent?"VOICE_REQUEST_ACCEPTED":"VOICE_NOT_SENT",Map.of("provider","Exotel"));
        }
    }

    public JsonNode uploadPolicy(String token,UUID id,MultipartFile file){
        requireOps(token);
        if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.brands WHERE id=?)",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(file.getSize()>5_000_000)throw new ResponseStatusException(HttpStatusCode.valueOf(413));
        // Persist the requirement before indexing. Failed or incomplete upload cannot silently allow actions.
        db.update("INSERT INTO ndr.brand_policy_index_state(brand_id,status) VALUES (?, 'PENDING') ON CONFLICT(brand_id) DO UPDATE SET status='PENDING',updated_at=now()",id);
        try{
            var form=new LinkedMultiValueMap<String,Object>();form.add("brand_id",id.toString());
            var resource=new ByteArrayResource(file.getBytes()){public String getFilename(){return "policy";}};
            var headers=new HttpHeaders();headers.setContentType(MediaType.parseMediaType(Objects.toString(file.getContentType(),"application/octet-stream")));
            form.add("file",new HttpEntity<>(resource,headers));
            JsonNode result=ai.post().uri("/internal/policies").contentType(MediaType.MULTIPART_FORM_DATA).body(form).retrieve().body(JsonNode.class);
            int chunks=result.path("chunk_count").asInt(0);
            if(chunks<1)throw new IllegalStateException("Policy index empty");
            db.update("UPDATE ndr.brand_policy_index_state SET status='READY',required_chunks=greatest(required_chunks,?),updated_at=now() WHERE brand_id=?",chunks,id);
            return result;
        }catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Policy indexing failed");}
    }
    public String metaVerify(String mode,String verify,String challenge){
        if(metaVerify.isBlank()||!metaVerify.equals(verify)||!mode.equals("subscribe"))throw new ResponseStatusException(HttpStatus.FORBIDDEN);return challenge;
    }
    @Transactional
    public Map<String,Object> metaInbound(String signature,String raw){
        try{if(metaSecret.isBlank()||signature==null)throw new IllegalArgumentException();
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(metaSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            String expected="sha256="+HexFormat.of().formatHex(mac.doFinal(raw.getBytes(StandardCharsets.UTF_8)));
            if(!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),signature.getBytes(StandardCharsets.UTF_8)))throw new IllegalArgumentException();
        }catch(Exception e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);}
        JsonNode root=json.readTree(raw);
        for(JsonNode entry:root.path("entry"))for(JsonNode change:entry.path("changes"))for(JsonNode m:change.path("value").path("messages")){
            String phone=m.path("from").asText(),text=m.path("text").path("body").asText(),mid=m.path("id").asText();
            if(text.isBlank())text=m.path("button").path("text").asText();
            String buttonId=m.path("interactive").path("button_reply").path("id").asText("");
            if(text.isBlank())text=m.path("interactive").path("button_reply").path("title").asText();
            if(!channels.allowed(phone)||text.isBlank()||mid.isBlank())continue;
            var matches=db.queryForList("""
              SELECT v.id,v.case_id FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
              JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers cu ON cu.id=s.customer_id
              WHERE v.mode IN ('AI','HUMAN') AND NOT cu.opted_out AND regexp_replace(cu.phone,'[^0-9]','','g')=?
              ORDER BY v.created_at DESC LIMIT 2
              """,phone);
            if(matches.size()!=1)continue;
            UUID id=uuid(matches.getFirst().get("id"));var current=row(id,true);
            int inserted=db.update("INSERT INTO ndr.channel_receipts(provider,message_id) VALUES ('meta',?) ON CONFLICT DO NOTHING",mid);
            if(inserted==0)continue;
            timeline(uuid(matches.getFirst().get("case_id")),"META_CUSTOMER_MESSAGE",Map.of());
            if(m.path("type").asText().equals("button")&&!json.readTree(str(current,"state_json")).path("anomaly_pending").asBoolean(false)){
                timeline(uuid(current.get("case_id")),"STALE_META_CONFIRMATION",Map.of());
                continue;
            }
            if(m.path("type").asText().equals("interactive")||!buttonId.isBlank()){
                var draft=json.readTree(str(current,"state_json"));
                text=ConfirmationButton.answer(buttonId,id,confirmationRevision(current,draft));
                if(text.isBlank()){
                    timeline(uuid(current.get("case_id")),"STALE_META_CONFIRMATION",Map.of());
                    channels.meta(phone,ConversationText.say(str(current,"language"),"proposal_withdrawn"));
                    continue;
                }
            }
            Map<String,Object> response=handle(id,text);
            var updated=row(id,false);
            ObjectNode updatedState=(ObjectNode)json.readTree(str(updated,"state_json"));
            // Track the source of a newly pending AI action; recovery must reply to the original channel.
            if(updatedState.hasNonNull("pending_action_id")&&!json.readTree(str(current,"state_json")).hasNonNull("pending_action_id")){
                updatedState.put("pending_action_channel","meta");state(id,updatedState,str(updated,"language"));
            }
            String revision=confirmationRevision(updated,updatedState);
            JsonNode replies=json.valueToTree(response).path("messages");
            for(JsonNode reply:replies){
                String replyText=reply.path("text").asText();
                boolean sent=revision.isBlank()||replies.size()!=1?channels.meta(phone,replyText):channels.metaProposal(phone,replyText,id,revision);
                timeline(uuid(matches.getFirst().get("case_id")),sent?"META_REPLY_ACCEPTED":"META_REPLY_NOT_SENT",Map.of());
            }
        }
        return Map.of("accepted",true);
    }
    // At most one open conversation per opted-in test number. Never infer consent from a TMS phone field.
    private boolean uniqueMetaRecipient(UUID id,String phone){
        if(!channels.allowed(phone))return false;
        String normalized=phone.replaceAll("[^0-9]","");
        var matches=db.queryForList("""
            SELECT v.id FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
            JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers u ON u.id=s.customer_id
            WHERE v.mode IN ('AI','HUMAN') AND NOT u.opted_out AND regexp_replace(u.phone,'[^0-9]','','g')=?
            LIMIT 2
            """,normalized);
        return matches.size()==1&&id.equals(matches.getFirst().get("id"))&&!Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM ndr.customers u WHERE regexp_replace(u.phone,'[^0-9]','','g')=? AND u.opted_out)
            """,Boolean.class,normalized));
    }
    private boolean startMetaOnce(UUID id,Map<String,Object> r){
        if(!channels.startConfigured()||!"AI".equals(r.get("mode"))||paused(id))return false;
        String phone=db.queryForObject("SELECT phone FROM ndr.customers WHERE id=?",String.class,r.get("customer_id"));
        if(!uniqueMetaRecipient(id,phone))return false;
        UUID caseId=uuid(r.get("case_id"));
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind IN
                ('META_TEMPLATE_ATTEMPTED','META_TEMPLATE_ACCEPTED','ANOMALY_META_ATTEMPTED','META_CUSTOMER_MESSAGE'))
            """,Boolean.class,caseId)))return Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind='META_TEMPLATE_ACCEPTED')",Boolean.class,caseId));
        timeline(caseId,"META_TEMPLATE_ATTEMPTED",Map.of());
        boolean sent=channels.startTemplate(phone);
        timeline(caseId,sent?"META_TEMPLATE_ACCEPTED":"META_TEMPLATE_NOT_SENT",Map.of());
        return sent;
    }
    @Transactional
    public void automaticMetaOutreach(){
        // Opt-in separately from template configuration. Both templates must be ready.
        if(!metaAutoEnabled||!channels.startConfigured()||!channels.anomalyConfigured())return;
        for(String phone:channels.testRecipients()){
            if(Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM ndr.customers WHERE opted_out AND regexp_replace(phone,'[^0-9]','','g')=?)
                """,Boolean.class,phone)))continue;
            var active=db.queryForList("""
                SELECT v.id FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
                JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers u ON u.id=s.customer_id
                WHERE v.mode IN ('AI','HUMAN') AND regexp_replace(u.phone,'[^0-9]','','g')=?
                LIMIT 2
                """,phone);
            if(active.size()>1)continue;
            UUID id;
            if(active.size()==1)id=uuid(active.getFirst().get("id"));
            else{
                var cases=db.queryForList("""
                    SELECT c.id,c.reason_code,s.status,s.brand_id,b.name AS brand,u.preferred_language
                    FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id
                    JOIN ndr.brands b ON b.id=s.brand_id JOIN ndr.customers u ON u.id=s.customer_id
                    WHERE c.status='OPEN' AND NOT u.opted_out AND regexp_replace(u.phone,'[^0-9]','','g')=?
                      AND NOT EXISTS(SELECT 1 FROM ndr.conversations v WHERE v.case_id=c.id)
                    ORDER BY c.priority_score DESC,c.attempted_at ASC LIMIT 1 FOR UPDATE OF c SKIP LOCKED
                    """,phone);
                if(cases.isEmpty())continue;
                var c=cases.getFirst();UUID caseId=uuid(c.get("id"));
                String lang=defaultLang(str(c,"preferred_language"));
                var cfg=db.queryForList("SELECT languages::text AS languages FROM ndr.brand_config WHERE brand_id=?",c.get("brand_id"));
                if(!cfg.isEmpty()){
                    var permitted=json.readTree(str(cfg.getFirst(),"languages"));
                    boolean found=false;for(JsonNode option:permitted)if(lang.equals(option.asText()))found=true;
                    if(!found&&permitted.isArray()&&!permitted.isEmpty())lang=defaultLang(permitted.get(0).asText());
                }
                ObjectNode draft=json.createObjectNode();draft.put("external_status",str(c,"status"));
                if("ADDRESS_ISSUE".equals(str(c,"reason_code"))){draft.put("intent","address");draft.put("expected_field","line1");}
                if(db.update("INSERT INTO ndr.conversations(case_id,language,mode,state) VALUES (?,?,'AI',CAST(? AS JSONB)) ON CONFLICT(case_id) DO NOTHING",caseId,lang,draft.toString())!=1)continue;
                id=db.queryForObject("SELECT id FROM ndr.conversations WHERE case_id=?",UUID.class,caseId);
                var r=row(id,true);String anomaly=prepareAnomaly(id,r,draft,lang);
                message(id,"AGENT",str(c,"brand")+" — "+(anomaly.isBlank()?ConversationText.start(str(c,"reason_code"),lang):anomaly)+" "+ConversationText.say(lang,"choose_language"));
                db.update("UPDATE ndr.cases SET status='IN_PROGRESS' WHERE id=? AND status='OPEN'",caseId);
                timeline(caseId,"CONVERSATION_STARTED",Map.of("source","automatic_meta"));
            }
            var r=row(id,true);
            if(!"AI".equals(r.get("mode"))||Boolean.TRUE.equals(r.get("opted_out"))||r.get("last_customer_at")!=null||paused(id))continue;
            if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.actions WHERE conversation_id=?)",Boolean.class,id)))continue;
            ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
            UUID caseId=uuid(r.get("case_id"));
            boolean screened=Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind IN ('SHIPMENT_ANOMALY_FLAGGED','SHIPMENT_ANOMALY_CHECKED'))
                """,Boolean.class,caseId));
            if(!screened&&!draft.path("anomaly_pending").asBoolean(false)){
                String anomaly=prepareAnomaly(id,r,draft,str(r,"language"));
                if(!anomaly.isBlank())message(id,"AGENT",anomaly);
                screened=Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind IN ('SHIPMENT_ANOMALY_FLAGGED','SHIPMENT_ANOMALY_CHECKED'))
                    """,Boolean.class,caseId));
                if(!screened)continue;
            }
            if(draft.path("anomaly_pending").asBoolean(false))notifyAnomalyOnce(id,r);
            else startMetaOnce(id,r);
        }
    }
    private boolean notifyAnomalyOnce(UUID id,Map<String,Object> r){
        // Do not send external test traffic without configured approved template AND phone allowlist.
        if(!channels.anomalyConfigured())return false;
        String phone=db.queryForObject("SELECT phone FROM ndr.customers WHERE id=?",String.class,r.get("customer_id"));
        if(!uniqueMetaRecipient(id,phone)||paused(id))return false;
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind='ANOMALY_META_ATTEMPTED')",Boolean.class,r.get("case_id"))))
            return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ndr.timeline WHERE case_id=? AND kind='ANOMALY_META_ACCEPTED')",Boolean.class,r.get("case_id")));
        // Persist attempt in the case audit; no blind retries of ambiguous Meta requests.
        timeline(uuid(r.get("case_id")),"ANOMALY_META_ATTEMPTED",Map.of());
        boolean sent=channels.anomalyTemplate(phone);
        timeline(uuid(r.get("case_id")),sent?"ANOMALY_META_ACCEPTED":"ANOMALY_META_NOT_CONFIRMED",Map.of());
        return sent;
    }
    @Transactional
    public void detectAnomalies(){
        if(!anomalyAutoEnabled)return;
        // Do not generate new conversations for already resolved cases, opted-out customers, or cases with a conversation.
        JsonNode result;
        try{result=post(ai,"/internal/shipment-anomalies",Map.of("rows",anomalyRows(null,"")));}
        catch(Exception e){return;}
        int created=0;
        for(JsonNode alert:result.path("alerts")){
            if(created>=10)break;
            UUID brand;
            try{brand=UUID.fromString(alert.path("brand").asText());}catch(IllegalArgumentException e){continue;}
            var rows=db.queryForList("""
                SELECT c.id AS case_id,s.awb,s.brand_id,cu.id AS customer_id,cu.preferred_language,b.name AS brand
                FROM ndr.cases c JOIN ndr.shipments s ON s.id=c.shipment_id
                JOIN ndr.customers cu ON cu.id=s.customer_id JOIN ndr.brands b ON b.id=s.brand_id
                WHERE s.awb=? AND s.brand_id=? AND c.status='OPEN' AND NOT cu.opted_out
                  AND NOT EXISTS(SELECT 1 FROM ndr.conversations v WHERE v.case_id=c.id)
                ORDER BY c.attempted_at DESC LIMIT 1 FOR UPDATE OF c SKIP LOCKED
                """,alert.path("awb").asText(),brand);
            if(rows.isEmpty())continue;
            var r=rows.getFirst();UUID caseId=uuid(r.get("case_id"));
            String recipient=db.queryForObject("SELECT phone FROM ndr.customers WHERE id=?",String.class,r.get("customer_id"));
            if(channels.allowed(recipient)&&Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id
                    JOIN ndr.shipments s ON s.id=c.shipment_id JOIN ndr.customers u ON u.id=s.customer_id
                    WHERE v.mode IN ('AI','HUMAN') AND regexp_replace(u.phone,'[^0-9]','','g')=?)
                """,Boolean.class,recipient.replaceAll("[^0-9]",""))))continue;
            String lang=defaultLang(str(r,"preferred_language"));
            var configs=db.queryForList("SELECT languages::text AS languages FROM ndr.brand_config WHERE brand_id=?",brand);
            if(!configs.isEmpty()){
                var permitted=json.readTree(str(configs.getFirst(),"languages"));
                boolean found=false;for(JsonNode option:permitted)if(lang.equals(option.asText()))found=true;
                if(!found&&permitted.isArray()&&!permitted.isEmpty())lang=defaultLang(permitted.get(0).asText());
            }
            ObjectNode draft=json.createObjectNode();draft.put("anomaly_pending",true);draft.set("anomaly_reasons",alert.path("reasons"));
            int inserted=db.update("INSERT INTO ndr.conversations(case_id,mode,language,state) VALUES (?, 'AI', ?, CAST(? AS JSONB)) ON CONFLICT(case_id) DO NOTHING",caseId,lang,draft.toString());
            if(inserted==0)continue;
            UUID id=db.queryForObject("SELECT id FROM ndr.conversations WHERE case_id=?",UUID.class,caseId);
            int quantity=alert.path("details").path("identical_quantity").asInt(0);
            message(id,"AGENT",str(r,"brand")+" — "+(quantity>=5?ConversationText.say(lang,"anomaly_quantity")+" "+quantity+". ":"")+ConversationText.say(lang,"anomaly_prompt"));
            db.update("UPDATE ndr.cases SET status='IN_PROGRESS' WHERE id=? AND status='OPEN'",caseId);
            timeline(caseId,"SHIPMENT_ANOMALY_FLAGGED",Map.of("reasons",alert.path("reasons"),"source","scheduled_scan"));
            notifyAnomalyOnce(id,r);
            created++;
        }
    }
    private List<Map<String,Object>> anomalyRows(UUID brand,String target){
        // Distinct shipments; same brand and customer IDs are local pseudonyms, not phone/name.
        var rows=db.queryForList("""
          SELECT s.awb,b.id::text AS brand_key,b.name AS brand,s.customer_id::text AS customer_id,
          s.items::text AS items_json,s.cod_amount,latest.attempt_no,latest.pincode,
          latest.attempted_at::text AS attempted_at
          FROM ndr.shipments s JOIN ndr.brands b ON b.id=s.brand_id
          JOIN LATERAL (SELECT c.attempt_no,c.attempted_at,a.pincode FROM ndr.cases c
            JOIN ndr.addresses a ON a.id=c.address_id WHERE c.shipment_id=s.id
            ORDER BY c.attempted_at DESC LIMIT 1) latest ON true
          WHERE (CAST(? AS uuid) IS NULL OR s.brand_id=CAST(? AS uuid))
          ORDER BY (s.awb=?) DESC,latest.attempted_at DESC LIMIT 2500
          """,brand,brand,target);
        List<Map<String,Object>> safe=new ArrayList<>();
        for(var row:rows){
            Map<String,Object> copy=new LinkedHashMap<>(row);
            copy.put("brand",row.get("brand_key"));copy.remove("brand_key");
            copy.put("items",json.readTree(str(row,"items_json")));copy.remove("items_json");
            // Retain only region prefix for geographic comparison.
            String pin=str(row,"pincode");copy.put("pincode",pin.length()>=3?pin.substring(0,3):"");
            safe.add(copy);
        }
        return safe;
    }
    private String prepareAnomaly(UUID id,Map<String,Object> r,ObjectNode draft,String lang){
        try{
            JsonNode result=post(ai,"/internal/shipment-anomalies",Map.of("rows",anomalyRows(uuid(r.get("brand_id")),str(r,"awb"))));
            for(JsonNode alert:result.path("alerts"))if(str(r,"awb").equals(alert.path("awb").asText())){
                draft.put("anomaly_pending",true);draft.set("anomaly_reasons",alert.path("reasons"));state(id,draft,lang);
                timeline(uuid(r.get("case_id")),"SHIPMENT_ANOMALY_FLAGGED",Map.of("reasons",alert.path("reasons")));
                int count=alert.path("details").path("identical_quantity").asInt(0);
                return (count>=5?ConversationText.say(lang,"anomaly_quantity")+" "+count+". ":"")+ConversationText.say(lang,"anomaly_prompt");
            }
            timeline(uuid(r.get("case_id")),"SHIPMENT_ANOMALY_CHECKED",Map.of("flagged",false));
        }catch(Exception e){timeline(uuid(r.get("case_id")),"SHIPMENT_ANOMALY_UNAVAILABLE",Map.of());}
        return "";
    }
    public JsonNode anomalies(String token){
        requireOps(token);
        try{
            ObjectNode result=(ObjectNode)post(ai,"/internal/shipment-anomalies",Map.of("rows",anomalyRows(null,"")));
            for(JsonNode alert:result.path("alerts")){
                var names=db.queryForList("SELECT name FROM ndr.brands WHERE id=?",UUID.fromString(alert.path("brand").asText()));
                if(!names.isEmpty())((ObjectNode)alert).put("brand",str(names.getFirst(),"name"));
            }
            return result;
        }catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Anomaly scan unavailable");}
    }
    public Map<String,Object> evaluation(String token,UUID id){
        requireOps(token);requireEval();var r=row(id,false);
        return Map.of("outcome",str(r,"outcome"),"mode",str(r,"mode"),"actions",db.queryForList("SELECT action_type,status,payload::text AS payload FROM ndr.actions WHERE conversation_id=? ORDER BY created_at",id),
          "events",db.queryForList("SELECT kind,detail::text AS detail FROM ndr.timeline WHERE case_id=? ORDER BY id",r.get("case_id")),
          "reminder",r.get("reminder_at")!=null);
    }
    @Transactional
    public Map<String,Object> notifyMeta(String token,UUID id){
        requireOps(token);var r=row(id,true);
        if(!"AI".equals(r.get("mode"))||Boolean.TRUE.equals(r.get("opted_out")))throw new ResponseStatusException(HttpStatus.CONFLICT);
        ObjectNode draft=(ObjectNode)json.readTree(str(r,"state_json"));
        if(draft.path("anomaly_pending").asBoolean(false)){
            return Map.of("accepted",notifyAnomalyOnce(id,r));
        }
        return Map.of("accepted",startMetaOnce(id,r));
    }
    private boolean paused(UUID id){return new OperatorControl(db).paused(id);}
}
