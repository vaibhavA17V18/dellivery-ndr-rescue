package com.dellivery.ndr.conversation;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
class RecoveryGuidanceTest {
    @Test void firstFrustrationGetsGuidanceNotAutomaticHandoff(){
        assertTrue(RecoveryGuidance.offerGuidance(1,true));
        assertFalse(RecoveryGuidance.shouldEscalate(1,true,false));
    }
    @Test void continuedFrustrationAfterGuidanceEscalates(){
        assertTrue(RecoveryGuidance.shouldEscalate(2,true,true));
        assertFalse(RecoveryGuidance.shouldEscalate(2,false,true));
        assertTrue(RecoveryGuidance.shouldEscalate(3,false,true));
        assertTrue(RecoveryGuidance.shouldEscalate(4,false,false));
    }
    @Test void realProgressResetsStall(){
        var state=new ObjectMapper().createObjectNode().put("clarification_count",2).put("guidance_offered",true);
        RecoveryGuidance.progress(state);
        assertEquals(0,state.path("clarification_count").asInt());
        assertFalse(state.has("guidance_offered"));
        assertTrue(RecoveryGuidance.frustrated("I told you already",false));
        assertFalse(RecoveryGuidance.frustrated("Pune",false));
    }
}
