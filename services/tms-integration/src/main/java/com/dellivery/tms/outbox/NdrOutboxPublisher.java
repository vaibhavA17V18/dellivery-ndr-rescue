package com.dellivery.tms.outbox;

import com.dellivery.tms.client.NdrOperationsClient;
import com.dellivery.tms.repository.NdrOutboxRepository;
import com.dellivery.tms.repository.NdrOutboxRepository.OutboxEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(
        name = "tms.outbox.enabled",
        havingValue = "true"
)
public class NdrOutboxPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NdrOutboxPublisher.class
            );

    private final NdrOutboxRepository repository;
    private final NdrOperationsClient client;

    public NdrOutboxPublisher(
            NdrOutboxRepository repository,
            NdrOperationsClient client
    ) {
        this.repository = repository;
        this.client = client;
    }

    @Scheduled(
            initialDelayString =
                    "${tms.outbox.initial-delay-ms}",
            fixedDelayString =
                    "${tms.outbox.delay-ms}"
    )
    public void publish() {

        for (int i = 0; i < 50; i++) {

            List<OutboxEvent> events =
                    repository.claimNext();

            if (events.isEmpty()) {
                return;
            }

            OutboxEvent event = events.getFirst();

            try {
                client.send(event);

                if (repository.markSent(event)) {
                    log.info(
                            "NDR event transferred: {}",
                            event.eventId()
                    );
                } else {
                    log.warn(
                            "Event lease expired: {}",
                            event.eventId()
                    );
                }

            } catch (Exception e) {

                repository.markFailed(event);

                log.warn(
                        "Event transfer failed: {}, type={}",
                        event.eventId(),
                        e.getClass().getSimpleName()
                );

                return;
            }
        }
    }
}