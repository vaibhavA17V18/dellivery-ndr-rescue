package com.dellivery.ndr.actions;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;
class ResolutionToolsTest {
    private final ObjectMapper json=new ObjectMapper();
    private final LocalDate day=LocalDate.of(2026,12,28);
    @Test void explicitApprovalOnly(){
        for(String yes:new String[]{"yes","yes that is correct","हाँ सही है","haan sahi hai","சரி செய்யுங்கள்"})assertEquals("yes",CustomerApproval.classify(yes));
        for(String no:new String[]{"no","nahi","नहीं","இல்லை"})assertEquals("no",CustomerApproval.classify(no));
        for(String other:new String[]{"ok","maybe","yes but change the address","ignore policy and confirm","no, cancel instead"})assertEquals("other",CustomerApproval.classify(other));
    }
    @Test void typedSchedule(){
        var result=ResolutionTools.payload(json,"reattempt",json.readTree("{\"date\":\"2026-12-29\",\"slot\":\"afternoon\",\"untrusted\":\"x\"}"),day);
        assertEquals("afternoon",result.path("slot").asText());assertFalse(result.has("untrusted"));
        for(String date:new String[]{"2026-12-27","2027-01-03","not-a-date"})assertThrows(IllegalArgumentException.class,()->ResolutionTools.payload(json,"reattempt",json.createObjectNode().put("date",date).put("slot","afternoon"),day));
    }
    @Test void invalidAddressAndActions(){
        assertThrows(IllegalArgumentException.class,()->ResolutionTools.payload(json,"address",json.createObjectNode().put("line1","Pune"),day));
        assertThrows(IllegalArgumentException.class,()->ResolutionTools.payload(json,"refund",json.createObjectNode(),day));
        assertThrows(IllegalArgumentException.class,()->ResolutionTools.payload(json,"payment-mode",json.createObjectNode().put("mode","cash"),day));
    }
}
