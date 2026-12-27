package com.dellivery.ndr.conversation;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class ConversationDraftTest {
    @Test void blockedCancellationResumesAddressWithoutOldApproval(){
        var draft=new ObjectMapper().createObjectNode();
        draft.put("intent","address").put("line1","Flat 4").put("landmark","Library").put("city","Mumbai");
        draft.put("expected_field","pincode").put("awaiting_confirmation","address").put("confirmation_revision","old");
        var resumed=ConversationDraft.resumeAfterDenied(draft,"refuse");
        assertNotNull(resumed);
        assertEquals("Flat 4",resumed.path("line1").asText());
        assertEquals("Mumbai",resumed.path("city").asText());
        assertEquals("Library",resumed.path("landmark").asText());
        assertEquals("pincode",resumed.path("expected_field").asText());
        assertFalse(resumed.has("awaiting_confirmation"));
        assertFalse(resumed.has("confirmation_revision"));
        assertEquals("Flat 4, Library, Mumbai",ConversationDraft.addressSummary(resumed));
        assertTrue(draft.has("awaiting_confirmation"));
    }
    @Test void doesNotRestoreDeniedSameAction(){
        var draft=new ObjectMapper().createObjectNode().put("intent","address");
        assertNull(ConversationDraft.resumeAfterDenied(draft,"address"));
    }
}
