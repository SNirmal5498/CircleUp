package com.circleup.event.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
@Profile("prod")
public class ProductionConfigValidator {

    private static final Pattern IPV4_LOOPBACK_PATTERN =
            Pattern.compile("^127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$");

    private final JwtProperties jwtProperties;
    private final GroupServiceProperties groupServiceProperties;
    private final Environment environment;

    public ProductionConfigValidator(
            JwtProperties jwtProperties,
            GroupServiceProperties groupServiceProperties,
            Environment environment
    ) {
        this.jwtProperties = jwtProperties;
        this.groupServiceProperties = groupServiceProperties;
        this.environment = environment;
    }

    @PostConstruct
    public void validate() {
        jwtProperties.validate();
        groupServiceProperties.validate();
        validateRedisConfig();
        validateGroupServiceUrl(groupServiceProperties.getBaseUrl());
    }

    private void validateRedisConfig() {
        String redisHost =
                environment.getProperty("spring.data.redis.host");

        if (redisHost == null || redisHost.isBlank()
                || isLocalhost(redisHost)) {
            throw new IllegalStateException(
                    "REDIS_HOST must not point to localhost or loopback addresses in the prod profile."
            );
        }

        String rawTls =
                environment.getProperty("spring.data.redis.ssl.enabled");

        if (rawTls == null || rawTls.isBlank()) {
            throw new IllegalStateException(
                    "REDIS_SSL_ENABLED must be explicitly set to 'true' or 'false' in the prod profile."
            );
        }

        String normalized = rawTls.trim().toLowerCase(Locale.ROOT);

        if (!"true".equals(normalized) && !"false".equals(normalized)) {
            throw new IllegalStateException(
                    "REDIS_SSL_ENABLED must be either 'true' or 'false' in the prod profile."
            );
        }
    }

    private void validateGroupServiceUrl(String rawUrl) {
        URI uri;

        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException ex) {
            throw new IllegalStateException(
                    "GROUP_SERVICE_URL must be a valid absolute URL.",
                    ex
            );
        }

        String scheme = uri.getScheme() != null
                ? uri.getScheme().toLowerCase(Locale.ROOT)
                : "";

        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalStateException(
                    "GROUP_SERVICE_URL must use http or https in the prod profile."
            );
        }

        if (uri.getHost() == null || uri.getHost().isBlank()
                || isLocalhost(uri.getHost())) {
            throw new IllegalStateException(
                    "GROUP_SERVICE_URL must not point to localhost or loopback addresses in the prod profile."
            );
        }

        if (uri.getRawUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw new IllegalStateException(
                    "GROUP_SERVICE_URL must not contain credentials, query strings, or URL fragments."
            );
        }
    }

    private static boolean isLocalhost(String host) {
        if (host == null) {
            return false;
        }

        String lower = host.trim().toLowerCase(Locale.ROOT);

        while (lower.endsWith(".")) {
            lower = lower.substring(0, lower.length() - 1);
        }

        String unbracketed =
                (lower.startsWith("[") && lower.endsWith("]"))
                        ? lower.substring(1, lower.length() - 1)
                        : lower;

        if (unbracketed.startsWith("::ffff:")) {
            unbracketed =
                    unbracketed.substring("::ffff:".length());
        }

        return "localhost".equals(unbracketed)
                || unbracketed.endsWith(".localhost")
                || "0.0.0.0".equals(unbracketed)
                || "::".equals(unbracketed)
                || "::1".equals(unbracketed)
                || "0:0:0:0:0:0:0:1".equals(unbracketed)
                || "0:0:0:0:0:0:0:0".equals(unbracketed)
                || IPV4_LOOPBACK_PATTERN.matcher(unbracketed).matches();
    }
}
