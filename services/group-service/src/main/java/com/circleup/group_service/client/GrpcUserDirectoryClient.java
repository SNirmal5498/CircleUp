package com.circleup.group_service.client;

import java.io.File;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.circleup.group_service.exception.UserServiceUnavailableException;
import com.circleup.grpc.user.v1.BatchUsersRequest;
import com.circleup.grpc.user.v1.BatchUsersResponse;
import com.circleup.grpc.user.v1.UserExistsRequest;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import com.circleup.grpc.user.v1.UserSummary;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;
import jakarta.annotation.PreDestroy;

/**
 * gRPC client for internal User Service directory lookups over TLS 1.2/1.3 + mandatory mTLS.
 * Fails closed for {@code userExists} and returns empty map gracefully for {@code findDisplayNamesByUserIds}.
 */
@Component
@ConditionalOnProperty(name = "circleup.user-service.transport", havingValue = "grpc")
public class GrpcUserDirectoryClient implements UserDirectoryClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcUserDirectoryClient.class);

    private final ManagedChannel channel;
    private final UserServiceGrpc.UserServiceBlockingStub stub;
    private final Duration deadline;
    private final boolean ownsChannel;

    @Autowired
    public GrpcUserDirectoryClient(
            @Value("${circleup.user-service.grpc.target:circleup-user:9091}") String target,
            @Value("${circleup.user-service.grpc.tls-enabled:true}") boolean tlsEnabled,
            @Value("${circleup.user-service.grpc.cert-chain-path:}") String certChainPath,
            @Value("${circleup.user-service.grpc.private-key-path:}") String privateKeyPath,
            @Value("${circleup.user-service.grpc.trust-cert-path:}") String trustCertPath,
            @Value("${circleup.user-service.grpc.server-authority-override:}") String authorityOverride,
            @Value("${circleup.user-service.grpc.deadline:3s}") Duration deadline,
            Environment environment) {
        if (target == null || target.isBlank()) {
            throw new IllegalStateException("circleup.user-service.grpc.target must not be blank");
        }
        if (deadline == null || deadline.isNegative() || deadline.isZero()) {
            throw new IllegalStateException("circleup.user-service.grpc.deadline must be positive");
        }
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (!tlsEnabled && isProd) {
            throw new IllegalStateException("Plaintext gRPC is forbidden when the 'prod' profile is active.");
        }

        NettyChannelBuilder builder = NettyChannelBuilder.forTarget(target.trim());
        if (tlsEnabled) {
            builder.sslContext(buildMtlsSslContext(certChainPath, privateKeyPath, trustCertPath));
        } else {
            log.warn("Group Service UserDirectory gRPC client connecting WITHOUT TLS (non-production only)");
            builder.usePlaintext();
        }
        if (authorityOverride != null && !authorityOverride.isBlank()) {
            builder.overrideAuthority(authorityOverride.trim());
        }

        this.channel = builder.build();
        this.stub = UserServiceGrpc.newBlockingStub(this.channel);
        this.deadline = deadline;
        this.ownsChannel = true;
        log.info("Initialized User Service gRPC client targeting {} (tls={})", target.trim(), tlsEnabled);
    }

    GrpcUserDirectoryClient(ManagedChannel channel, Duration deadline) {
        this.channel = Objects.requireNonNull(channel, "channel must not be null");
        this.stub = UserServiceGrpc.newBlockingStub(channel);
        this.deadline = Objects.requireNonNull(deadline, "deadline must not be null");
        this.ownsChannel = false;
    }

    @Override
    public boolean userExists(String userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        try {
            return stub.withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)
                    .checkUserExists(UserExistsRequest.newBuilder().setUserId(userId.trim()).build())
                    .getExists();
        } catch (StatusRuntimeException ex) {
            log.warn("User Service gRPC invitee lookup failed (status={})", ex.getStatus().getCode());
            throw new UserServiceUnavailableException("Unable to verify invitee user at this time.", ex);
        } catch (RuntimeException ex) {
            log.warn("User Service gRPC invitee lookup failed ({})", ex.getClass().getSimpleName());
            throw new UserServiceUnavailableException("Unable to verify invitee user at this time.", ex);
        }
    }

    @Override
    public Map<String, String> findDisplayNamesByUserIds(Collection<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Set<String> uniqueIds = new LinkedHashSet<>();
        for (String id : userIds) {
            if (id != null && !id.isBlank()) {
                uniqueIds.add(id.trim());
            }
        }
        if (uniqueIds.isEmpty()) {
            return Map.of();
        }
        try {
            BatchUsersResponse response = stub.withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)
                    .getUsersByIds(BatchUsersRequest.newBuilder().addAllUserIds(uniqueIds).build());
            Map<String, String> namesById = new LinkedHashMap<>();
            for (UserSummary user : response.getUsersList()) {
                if (user != null && !user.getUserId().isBlank() && !user.getFullName().isBlank()) {
                    namesById.put(user.getUserId(), user.getFullName().trim());
                }
            }
            return namesById;
        } catch (StatusRuntimeException ex) {
            log.warn("User Service gRPC batch display-name lookup failed (status={})", ex.getStatus().getCode());
            return Map.of();
        } catch (RuntimeException ex) {
            log.warn("User Service gRPC batch display-name lookup failed ({})", ex.getClass().getSimpleName());
            return Map.of();
        }
    }

    private static SslContext buildMtlsSslContext(String certChainPath, String privateKeyPath, String trustCertPath) {
        File certChain = requireReadableFile(certChainPath, "circleup.user-service.grpc.cert-chain-path");
        File privateKey = requireReadableFile(privateKeyPath, "circleup.user-service.grpc.private-key-path");
        File trustCert = requireReadableFile(trustCertPath, "circleup.user-service.grpc.trust-cert-path");
        try {
            return GrpcSslContexts.forClient()
                    .keyManager(certChain, privateKey)
                    .trustManager(trustCert)
                    .protocols("TLSv1.3", "TLSv1.2")
                    .build();
        } catch (SSLException ex) {
            throw new IllegalStateException("Failed to configure mTLS SSLContext for User Service gRPC client", ex);
        }
    }

    private static File requireReadableFile(String path, String propertyName) {
        if (path == null || path.isBlank()) {
            throw new IllegalStateException("Required mTLS file path is not configured: " + propertyName);
        }
        File file = new File(path.trim());
        if (!file.isFile() || !file.canRead()) {
            throw new IllegalStateException("Required mTLS file is missing or unreadable for " + propertyName);
        }
        return file;
    }

    @PreDestroy
    public void shutdown() {
        if (ownsChannel && !channel.isShutdown()) {
            channel.shutdown();
            try {
                if (!channel.awaitTermination(5, TimeUnit.SECONDS)) {
                    channel.shutdownNow();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                channel.shutdownNow();
            }
        }
    }
}
