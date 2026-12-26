package com.dellivery.ndr.scheduling;

import com.dellivery.ndr.repository.NdrInboxRepository;
import com.dellivery.ndr.repository.NdrInboxRepository.InboxEvent;
import com.dellivery.ndr.service.RecoveryCaseProcessor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(
        name = "ndr.processing.enabled",
        havingValue = "true"
)
public class RecoveryCaseScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    RecoveryCaseScheduler.class
            );

    private final NdrInboxRepository inboxRepository;
    private final RecoveryCaseProcessor processor;
    private final TransactionTemplate transaction;

    public RecoveryCaseScheduler(
            NdrInboxRepository inboxRepository,
            RecoveryCaseProcessor processor,
            TransactionTemplate transaction
    ) {
        this.inboxRepository = inboxRepository;
        this.processor = processor;
        this.transaction = transaction;
    }

    @Scheduled(
            initialDelayString =
                    "${ndr.processing.initial-delay-ms}",
            fixedDelayString =
                    "${ndr.processing.delay-ms}"
    )
    public void processPendingEvents() {

        for (int i = 0; i < 50; i++) {

            AtomicReference<InboxEvent> current =
                    new AtomicReference<>();

            try {

                UUID caseId = transaction.execute(
                        status -> {

                            List<InboxEvent> events =
                                    inboxRepository
                                            .findNextPending();

                            if (events.isEmpty()) {
                                return null;
                            }

                            InboxEvent event =
                                    events.getFirst();

                            current.set(event);

                            return processor.process(event);
                        }
                );

                if (caseId == null) {
                    return;
                }

                log.info(
                        "Recovery case created: {}",
                        caseId
                );

            } catch (Exception e) {

                InboxEvent event = current.get();

                if (event == null) {
                    log.warn(
                            "Inbox processing unavailable: {}",
                            e.getClass().getSimpleName()
                    );
                    return;
                }

                try {
                    inboxRepository.markProcessingFailed(
                            event.eventId(),
                            event.attemptCount(),
                            e.getClass().getSimpleName()
                    );
                } catch (Exception updateError) {
                    log.warn(
                            "Could not record inbox failure: {}",
                            updateError.getClass()
                                    .getSimpleName()
                    );
                    return;
                }

                log.warn(
                        "Inbox event processing failed: {}, type={}",
                        event.eventId(),
                        e.getClass().getSimpleName()
                );
            }
        }
    }
}