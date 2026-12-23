package com.circleup.user_service.grpc;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for User Service's internal gRPC server (TLS 1.2/1.3 + mandatory mTLS).
 */
@Component
@ConfigurationProperties(prefix = "circleup.grpc.server")
public class GrpcServerProperties {

    private boolean enabled = false;
    private int port = 9091;
    private boolean tlsEnabled = true;
    private String certChainPath = "";
    private String privateKeyPath = "";
    private String trustCertPath = "";
    private String allowedDirectoryClients = "circleup-group";
    private String allowedSyncClients = "circleup-auth";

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

    public String getAllowedDirectoryClients() {
        return allowedDirectoryClients;
    }

    public void setAllowedDirectoryClients(String allowedDirectoryClients) {
        this.allowedDirectoryClients = allowedDirectoryClients;
    }

    public String getAllowedSyncClients() {
        return allowedSyncClients;
    }

    public void setAllowedSyncClients(String allowedSyncClients) {
        this.allowedSyncClients = allowedSyncClients;
    }

    public Set<String> parsedAllowedDirectoryClients() {
        return parseCsv(allowedDirectoryClients);
    }

    public Set<String> parsedAllowedSyncClients() {
        return parseCsv(allowedSyncClients);
    }

    private static Set<String> parseCsv(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
