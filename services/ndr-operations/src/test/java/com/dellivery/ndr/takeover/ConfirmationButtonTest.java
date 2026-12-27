package com.dellivery.ndr.takeover;
import java.util.UUID;
import com.dellivery.ndr.actions.ConfirmationButton;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ConfirmationButtonTest {
    @Test void bindsToExactProposalAndConversation(){
        UUID c=UUID.randomUUID();
        String rev=UUID.randomUUID().toString();
        String button=ConfirmationButton.id(c,rev,true);
        assertEquals("yes",ConfirmationButton.answer(button,c,rev));
        assertEquals("no",ConfirmationButton.answer(ConfirmationButton.id(c,rev,false),c,rev));
        assertEquals("",ConfirmationButton.answer(button,c,UUID.randomUUID().toString()));
        assertEquals("",ConfirmationButton.answer(button,UUID.randomUUID(),rev));
        assertEquals("",ConfirmationButton.answer(button,c,""));
        assertEquals("",ConfirmationButton.answer("Yes",c,rev));
    }
}
