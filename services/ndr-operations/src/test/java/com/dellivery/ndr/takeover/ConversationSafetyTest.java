package com.dellivery.ndr.takeover;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConversationSafetyTest {
    @Test void rejectsChatAsAddress(){
        assertFalse(ConversationSafety.validAddress("line1","done i did it bro"));
        assertFalse(ConversationSafety.validAddress("line1","then what to now"));
        assertFalse(ConversationSafety.validAddress("city","yes"));
        assertFalse(ConversationSafety.validAddress("line1","city:Pune"));
    }
    @Test void acceptsAddressFields(){
        assertTrue(ConversationSafety.validAddress("line1","Flat 4 Green Park"));
        assertTrue(ConversationSafety.validAddress("landmark","Law College"));
        assertTrue(ConversationSafety.validAddress("city","Pune"));
        assertTrue(ConversationSafety.validAddress("pincode","411041"));
        assertFalse(ConversationSafety.validAddress("pincode","41104"));
    }
    @Test void escalatesAfterFourFailures(){
        assertFalse(ConversationSafety.shouldHandoff(1));
        assertFalse(ConversationSafety.shouldHandoff(2));
        assertFalse(ConversationSafety.shouldHandoff(3));
        assertTrue(ConversationSafety.shouldHandoff(4));
    }
}
