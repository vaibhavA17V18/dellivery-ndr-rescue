package com.dellivery.tms.service;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
class WriteVerificationTest {
    private final ObjectMapper json=new ObjectMapper();
    @Test void exactAddress(){
        var p=json.readTree("{\"line1\":\"Flat 4\",\"landmark\":\"Library\",\"city\":\"Pune\",\"pincode\":\"411041\"}");
        assertTrue(WriteVerification.matches("A","address",p,json.readTree("{\"awb\":\"A\",\"address\":"+p+"}")));
        assertFalse(WriteVerification.matches("B","address",p,json.readTree("{\"awb\":\"A\",\"address\":"+p+"}")));
        assertFalse(WriteVerification.matches("A","address",p,json.readTree("{\"awb\":\"A\",\"address\":{\"line1\":\"Flat 4\"}}")));
    }
    @Test void noFalseReattempt(){
        var p=json.readTree("{\"date\":\"2026-12-28\",\"slot\":\"morning\"}");
        assertFalse(WriteVerification.matches("A","reattempt",p,json.readTree("{\"awb\":\"A\",\"status\":\"REATTEMPT_SCHEDULED\"}")));
        assertTrue(WriteVerification.matches("A","reattempt",p,json.readTree("{\"awb\":\"A\",\"next_attempt\":"+p+"}")));
    }
    @Test void noFalsePayment(){
        var p=json.readTree("{\"mode\":\"prepaid\"}");
        assertFalse(WriteVerification.matches("A","payment-mode",p,json.readTree("{\"awb\":\"A\",\"payment_mode\":\"PREPAID_PENDING\"}")));
        assertTrue(WriteVerification.matches("A","payment-mode",p,json.readTree("{\"awb\":\"A\",\"payment_mode\":\"PREPAID_PENDING\",\"payment_link\":\"https://example.test/link\"}")));
    }
    @Test void rtoAndOptOut(){
        var p=json.readTree("{}");
        assertTrue(WriteVerification.matches("A","rto",p,json.readTree("{\"awb\":\"A\",\"status\":\"RTO_CONFIRMED\"}")));
        assertTrue(WriteVerification.matches("A","opt-out",p,json.readTree("{\"awb\":\"A\",\"opted_out\":true}")));
        assertFalse(WriteVerification.matches("A","opt-out",p,json.readTree("{\"awb\":\"A\",\"opted_out\":false}")));
    }
}
