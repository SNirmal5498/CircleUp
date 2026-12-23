package com.circleup.group_service.grpc;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for Group Service's internal gRPC server (TLS 1.2/1.3 + mandatory mTLS).
 */
@Component
@ConfigurationProperties(prefix = "circleup.grpc.server")
public class GrpcServerProperties {

    private boolean enabled = true;
    private int port = 9093;
    private boolean tlsEnabled = true;
    private String certChainPath = "";
    private String privateKeyPath = "";
    private String trustCertPath = "";
    private String allowedClientIdentities = "circleup-expense,circleup-media,circleup-call";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public boolean isTlsEnabled() {
        return tlsEnabled;
    }

    public void setTlsEnabled(boolean tlsEnabled) {
        this.tlsEnabled = tlsEnabled;
    }

    public String getCertChainPath() {
        return certChainPath;
    }

    public void setCertChainPath(String certChainPath) {
        this.certChainPath = certChainPath;
    }

    public String getPrivateKeyPath() {
        return privateKeyPath;
    }

    public void setPrivateKeyPath(String privateKeyPath) {
        this.privateKeyPath = privateKeyPath;
    }

    public String getTrustCertPath() {
        return trustCertPath;
    }

    public void setTrustCertPath(String trustCertPath) {
        this.trustCertPath = trustCertPath;
    }

    public String getAllowedClientIdentities() {
        return allowedClientIdentities;
    }

    public void setAllowedClientIdentities(String allowedClientIdentities) {
        this.allowedClientIdentities = allowedClientIdentities;
    }

    public Set<String> parsedAllowedClientIdentities() {
        if (allowedClientIdentities == null || allowedClientIdentities.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(allowedClientIdentities.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
