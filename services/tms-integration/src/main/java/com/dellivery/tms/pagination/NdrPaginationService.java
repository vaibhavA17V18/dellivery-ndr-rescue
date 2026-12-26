package com.dellivery.tms.pagination;

import com.dellivery.tms.client.TmsApiClient;
import com.dellivery.tms.config.TmsApiProperties;
import com.dellivery.tms.repository.NdrEventRepository;
import com.dellivery.tms.repository.NdrPollRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

@Service
public class NdrPaginationService {

    private static final int MAX_PAGES = 10_000;

    private final TmsApiClient apiClient;
    private final TmsApiProperties properties;
    private final NdrEventRepository eventRepository;
    private final NdrPollRepository pollRepository;
    private final TransactionTemplate transactionTemplate;

    public NdrPaginationService(
            TmsApiClient apiClient,
            TmsApiProperties properties,
            NdrEventRepository eventRepository,
            NdrPollRepository pollRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.apiClient = apiClient;
        this.properties = properties;
        this.eventRepository = eventRepository;
        this.pollRepository = pollRepository;
        this.transactionTemplate =
                new TransactionTemplate(transactionManager);
    }

    public PollResult fetchAndStore(
            UUID connectionId,
            UUID pollId
    ) {

        int page = 1;

        int totalPages = 0;
        int totalReceived = 0;
        int totalInserted = 0;

        while (true) {

            if (totalPages >= MAX_PAGES) {
                throw new IllegalStateException(
                        "Maximum pagination limit exceeded"
                );
            }

            JsonNode response = apiClient.fetchNdrPage(
                    properties.getApiKey(),
                    page
            );

            if (response == null) {
                throw new IllegalStateException(
                        "Empty TMS response"
                );
            }

            JsonNode data = response.get("data");

            if (data == null || !data.isArray()) {
                throw new IllegalStateException(
                        "Invalid TMS data array"
                );
            }

            JsonNode nextPageNode =
                    response.get("next_page");

            if (nextPageNode == null) {
                throw new IllegalStateException(
                        "Missing next_page field"
                );
            }

            Integer nextPage;

            if (nextPageNode.isNull()) {
                nextPage = null;

            } else {

                if (!nextPageNode.isIntegralNumber()
                        || !nextPageNode.canConvertToInt()
                        || nextPageNode.asInt() <= page) {

                    throw new IllegalStateException(
                            "Invalid next_page value"
                    );
                }

                nextPage = nextPageNode.asInt();
            }

            int received = data.size();

            Integer inserted =
                    transactionTemplate.execute(status -> {

                        int saved = eventRepository.savePage(
                                connectionId,
                                data
                        );

                        pollRepository.updateProgress(
                                pollId,
                                received,
                                nextPage
                        );

                        return saved;
                    });

            if (inserted == null) {
                throw new IllegalStateException(
                        "Page transaction returned no result"
                );
            }

            totalPages++;
            totalReceived += received;
            totalInserted += inserted;

            if (nextPage == null) {
                break;
            }

            page = nextPage;
        }

        return new PollResult(
                totalPages,
                totalReceived,
                totalInserted
        );
    }

    public record PollResult(
            int pages,
            int received,
            int inserted
    ) {
    }
}