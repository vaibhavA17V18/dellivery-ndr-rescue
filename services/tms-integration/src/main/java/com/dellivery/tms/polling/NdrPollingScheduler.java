package com.dellivery.tms.polling;

import com.dellivery.tms.config.TmsApiProperties;
import com.dellivery.tms.pagination.NdrPaginationService;
import com.dellivery.tms.repository.TmsConnectionRepository;
import com.dellivery.tms.repository.NdrPollRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.UUID;

@Component
@ConditionalOnProperty(
        name = "tms.polling.enabled",
        havingValue = "true"
)
public class NdrPollingScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NdrPollingScheduler.class
            );

    private final NdrPaginationService paginationService;
    private final TmsApiProperties properties;
    private final TmsConnectionRepository connectionRepository;
    private final NdrPollRepository pollRepository;

    public NdrPollingScheduler(
            NdrPaginationService paginationService,
            TmsApiProperties properties,
            TmsConnectionRepository connectionRepository,
            NdrPollRepository pollRepository
    ) {
        this.paginationService = paginationService;
        this.properties = properties;
        this.connectionRepository = connectionRepository;
        this.pollRepository = pollRepository;
    }

    @Scheduled(
            initialDelayString = "${tms.polling.initial-delay-ms}",
            fixedDelayString = "${tms.polling.delay-ms}"
    )
    public void poll() {

        long start = System.currentTimeMillis();
        UUID pollId = null;

        try {

            UUID connectionId =
                    connectionRepository.findOrCreate(
                            properties.getApiKey()
                    );

            pollId = pollRepository.start(connectionId);

            log.info(
                    "NDR polling started: pollId={}",
                    pollId
            );

            NdrPaginationService.PollResult result =
                    paginationService.fetchAndStore(
                            connectionId,
                            pollId
                    );

            pollRepository.complete(pollId);

            log.info(
                    "NDR polling completed: " +
                            "pollId={}, pages={}, received={}, " +
                            "inserted={}, duplicates={}, durationMs={}",
                    pollId,
                    result.pages(),
                    result.received(),
                    result.inserted(),
                    result.received() - result.inserted(),
                    System.currentTimeMillis() - start
            );

        } catch (Exception e) {

            if (pollId != null) {

                try {
                    pollRepository.fail(pollId);

                } catch (Exception databaseError) {

                    log.warn(
                            "Could not update polling status: pollId={}",
                            pollId
                    );
                }
            }

            log.warn(
                    "NDR polling failed: pollId={}, errorType={}",
                    pollId,
                    e.getClass().getSimpleName()
            );
        }
    }
}