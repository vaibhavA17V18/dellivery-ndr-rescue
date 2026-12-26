
package com.dellivery.tms.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TmsApiProperties {

    private final String apiKey;

    public TmsApiProperties(
            @Value("${tms.api.key}") String apiKey) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(
                    "TMS API key is required");
        }

        this.apiKey = apiKey;
    }

    public String getApiKey() {
        return apiKey;
    }
}
