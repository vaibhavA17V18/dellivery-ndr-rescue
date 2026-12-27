package com.dellivery.ndr.conversation;

import com.dellivery.ndr.takeover.ConversationSafety;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Restore an interrupted, uncommitted draft, never an old approval. */
final class ConversationDraft {
    private static final List<String> ADDRESS=List.of("line1","landmark","city","pincode");
    private ConversationDraft(){}
    static ObjectNode resumeAfterDenied(ObjectNode before,String deniedIntent){
        String previous=before.path("intent").asText("");
        if(!Set.of("address","schedule","combined").contains(previous)||previous.equals(deniedIntent))return null;
        ObjectNode restored=before.deepCopy();
        restored.remove("awaiting_confirmation");
        restored.remove("confirmation_revision");
        restored.put("editing",true);
        restored.put("clarification_count",0);
        if(previous.equals("address")){
            restored.remove("expected_field");
            for(String f:ADDRESS)if(!ConversationSafety.validAddress(f,restored.path(f).asText(""))){
                restored.put("expected_field",f);break;
            }
        }
        return restored;
    }
    static boolean addressRecoveryTurn(ObjectNode state,String kind){
        return state.path("address_policy_denied").asBoolean(false)
            &&Set.of("unknown","clarify","followup","field_invalid","confirm","deny","offtopic").contains(kind);
    }
    static void rejectAddress(ObjectNode state){
        for(String f:List.of("line1","landmark","city","pincode","address_candidate","expected_field",
            "awaiting_confirmation","confirmation_revision","confirm_address","address_choice",
            "queued_schedule","semantic_proposal","editing","intent","date","slot"))state.remove(f);
        state.put("address_policy_denied",true);
        state.put("clarification_count",0);
    }
    static String addressSummary(ObjectNode state){
        List<String> values=new ArrayList<>();
        for(String f:ADDRESS){
            String v=state.path(f).asText("");
            if(ConversationSafety.validAddress(f,v))values.add(v);
        }
        return String.join(", ",values);
    }
}
