package com.dellivery.ndr.actions;
import com.dellivery.ndr.shipment.DeliverySlot;
import com.dellivery.ndr.takeover.ConversationSafety;
import tools.jackson.databind.*;
import tools.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.*;
/** Typed mutation tool arguments. No free-form SQL, URLs or arbitrary actions. */
public final class ResolutionTools {
    private ResolutionTools(){}
    public static ObjectNode payload(ObjectMapper json,String action,JsonNode input,LocalDate today){
        if(!input.isObject())throw new IllegalArgumentException("A payload object is required");
        ObjectNode out=json.createObjectNode();
        switch(action){
            case "address" -> {
                for(String field:List.of("line1","landmark","city","pincode")){
                    String value=input.path(field).asText("").strip();
                    if(!input.path(field).isTextual()||!ConversationSafety.validAddress(field,value))throw new IllegalArgumentException("Invalid "+field);
                    out.put(field,value);
                }
            }
            case "reattempt" -> {
                String date=input.path("date").asText(),slot=input.path("slot").asText();
                try{if(!DeliverySlot.valid(LocalDate.parse(date),today,slot))throw new IllegalArgumentException("Invalid delivery date or slot");}
                catch(java.time.DateTimeException e){throw new IllegalArgumentException("Invalid date");}
                out.put("date",date);out.put("slot",slot);out.put("note","Customer requested via NDR Rescue");
            }
            case "rto" -> out.put("reason","Customer explicitly declined or denied order");
            case "payment-mode" -> {
                if(!"prepaid".equals(input.path("mode").asText()))throw new IllegalArgumentException("Only prepaid is supported");
                out.put("mode","prepaid");
            }
            default -> throw new IllegalArgumentException("Unsupported TMS action");
        }
        return out;
    }
}
