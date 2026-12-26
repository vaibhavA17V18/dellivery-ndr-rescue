package com.dellivery.tms.client;

import com.dellivery.tms.ratelimit.TmsRateLimiter;
import com.dellivery.tms.retry.TmsRetryExecutor;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import tools.jackson.databind.JsonNode;

import java.time.Duration;

@Component
public class TmsApiClient {

    private final RestClient restClient;
    private final TmsRateLimiter rateLimiter;
    private final TmsRetryExecutor retryExecutor;

    public TmsApiClient(
            @Value("${tms.api.base-url}") String baseUrl,
            TmsRateLimiter rateLimiter,
            TmsRetryExecutor retryExecutor
    ) {

        SimpleClientHttpRequestFactory factory =
                new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();

        this.rateLimiter = rateLimiter;
        this.retryExecutor = retryExecutor;
    }

    public JsonNode fetchNdrPage(String apiKey, int page) {

        return retryExecutor.execute(() -> {

            rateLimiter.acquireForPolling(apiKey);

            return restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1/ndr")
                            .queryParam("status", "open")
                            .queryParam("page", page)
                            .queryParam("per_page", 50)
                            .build())
                    .headers(headers ->
                            headers.setBearerAuth(apiKey))
                    .retrieve()
                    .body(JsonNode.class);
        });
    }
}