package com.dellivery.ndr.service;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ChannelOutreachTest {
    private ChannelService channel(String recipients,String standard,String anomaly){
        return new ChannelService("fake-token","fake-id","v25.0",recipients,
            "","","","","","",standard,"en_US",anomaly,"en_US");
    }
    @Test void explicitRecipientAndTemplateRequired(){
        var service=channel("+91 9999999999,919999999999,","normal","anomaly");
        assertEquals(List.of("919999999999"),service.testRecipients());
        assertTrue(service.allowed("919999999999"));
        assertFalse(service.allowed("918888888888"));
        assertTrue(service.startConfigured());
        assertTrue(service.anomalyConfigured());
        assertFalse(channel("","normal","").anomalyConfigured());
        assertFalse(channel("","","anomaly").startConfigured());
        assertTrue(channel("","","").testRecipients().isEmpty());
    }
}
