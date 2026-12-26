package com.dellivery.tms.client;

import com.dellivery.tms.repository.NdrOutboxRepository.OutboxEvent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

import java.time.Duration;

@Component
public class NdrOperationsClient {

    private final RestClient restClient;
    private final String internalToken;

    public NdrOperationsClient(
            @Value("${ndr.operations.base-url}")
            String baseUrl,

            @Value("${internal.service.token}")
            String internalToken
    ) {
        if (internalToken == null ||
                internalToken.isBlank()) {
            throw new IllegalArgumentException(
                    "Internal service token is required"
            );
        }

        SimpleClientHttpRequestFactory factory =
                new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(
                Duration.ofSeconds(5)
        );

        factory.setReadTimeout(
                Duration.ofSeconds(10)
        );

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();

        this.internalToken = internalToken;
    }

    public void send(OutboxEvent event) {
        JsonNode response = restClient.post()
                .uri("/internal/ndr/events")
                .header(
                        "X-Internal-Token",
                        internalToken
                )
                .contentType(MediaType.APPLICATION_JSON)
                .body(event.payload())
                .retrieve()
                .body(JsonNode.class);

        if (response == null ||
                !response.path("accepted").asBoolean(false) ||
                !event.eventId().toString().equals(
                        response.path("event_id").asText()
                )) {
            throw new IllegalStateException(
                    "Invalid NDR acknowledgement"
            );
        }
    }
}