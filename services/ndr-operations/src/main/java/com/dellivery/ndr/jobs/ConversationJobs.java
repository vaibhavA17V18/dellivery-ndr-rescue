package com.dellivery.ndr.jobs;
import com.dellivery.ndr.conversation.ConversationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class ConversationJobs {
    private final ConversationService conversations;
    public ConversationJobs(ConversationService conversations){this.conversations=conversations;}
    @Scheduled(fixedDelay=3000,initialDelay=5000)
    public void recovery(){conversations.recoverPendingWrite();}
    @Scheduled(fixedDelay=300000,initialDelay=90000)
    public void shipmentAnomalies(){conversations.detectAnomalies();}
    @Scheduled(fixedDelay=30000,initialDelay=120000)
    public void metaOutreach(){conversations.automaticMetaOutreach();}
    @Scheduled(fixedDelay=30000,initialDelay=30000)
    public void reminders(){conversations.reminders();}
}
