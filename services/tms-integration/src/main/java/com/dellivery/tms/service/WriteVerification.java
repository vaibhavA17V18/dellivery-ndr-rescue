package com.dellivery.tms.service;

import tools.jackson.databind.JsonNode;
import java.util.List;

/** Verify the intended effect against the current GET shipment, never merely a 2xx status. */
public final class WriteVerification {
    private WriteVerification(){}
    private static boolean field(JsonNode actual,JsonNode expected,String field){
        return expected.path(field).isTextual() && actual.path(field).isTextual()
            && expected.path(field).asText().strip().equalsIgnoreCase(actual.path(field).asText().strip());
    }
    public static boolean matches(String awb,String action,JsonNode expected,JsonNode shipment){
        if(shipment==null||!shipment.isObject()||!awb.equals(shipment.path("awb").asText()))return false;
        return switch(action){
            case "address" -> List.of("line1","landmark","city","pincode").stream()
                .allMatch(f->field(shipment.path("address"),expected,f));
            case "reattempt" -> field(shipment.path("next_attempt"),expected,"date")
                && field(shipment.path("next_attempt"),expected,"slot");
            case "rto" -> "RTO_CONFIRMED".equals(shipment.path("status").asText());
            case "opt-out" -> shipment.path("opted_out").asBoolean(false);
            case "payment-mode" -> "PREPAID_PENDING".equals(shipment.path("payment_mode").asText())
                && shipment.path("payment_link").asText("").startsWith("https://");
            default -> false;
        };
    }
}
