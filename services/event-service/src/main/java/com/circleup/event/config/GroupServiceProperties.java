package com.circleup.event.config;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Externalized HTTP client configuration for verifying
 * group membership against Group Service.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.group-service")
public class GroupServiceProperties {

    @NotBlank(message = "Group Service base URL must not be blank")
    private String baseUrl = "http://localhost:8083";

    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(2);

    @NotNull
    private Duration readTimeout = Duration.ofSeconds(3);

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    @PostConstruct
    public void validate() {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException(
                    "Group Service base URL must not be blank.");
        }

        if (connectTimeout == null || connectTimeout.isNegative()
                || connectTimeout.isZero()) {
            throw new IllegalStateException(
                    "Group Service connect timeout must be positive.");
        }

        if (readTimeout == null || readTimeout.isNegative()
                || readTimeout.isZero()) {
            throw new IllegalStateException(
                    "Group Service read timeout must be positive.");
        }
    }
}
