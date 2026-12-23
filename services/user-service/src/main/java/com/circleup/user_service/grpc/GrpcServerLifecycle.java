package com.circleup.user_service.grpc;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.ClientAuth;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;

/**
 * Manages the lifecycle of User Service's Netty gRPC server with strict TLS 1.2/1.3
 * and mandatory mutual TLS (mTLS). Refuses plaintext gRPC in production.
 */
@Component
public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);

    private final GrpcServerProperties properties;
    private final UserGrpcService userGrpcService;
    private final Environment environment;

    private volatile Server server;
    private volatile boolean running;

    public GrpcServerLifecycle(
            GrpcServerProperties properties,
            UserGrpcService userGrpcService,
            Environment environment) {
        this.properties = properties;
        this.userGrpcService = userGrpcService;
        this.environment = environment;
    }

    @Override
    public void start() {
        if (!properties.isEnabled()) {
            log.info("User Service gRPC server is disabled (circleup.grpc.server.enabled=false)");
            return;
        }

        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (!properties.isTlsEnabled() && isProd) {
            throw new IllegalStateException("Plaintext gRPC is forbidden when the 'prod' profile is active.");
        }

        NettyServerBuilder builder = NettyServerBuilder.forPort(properties.getPort());
        if (properties.isTlsEnabled()) {
            SslContext sslContext = buildMtlsSslContext(properties);
            builder.sslContext(sslContext);
            builder.addService(ServerInterceptors.intercept(
                    userGrpcService,
                    new MtlsClientIdentityInterceptor(
                            properties.parsedAllowedDirectoryClients(),
                            properties.parsedAllowedSyncClients())));
        } else {
            log.warn("Starting User Service gRPC server WITHOUT TLS (non-production only)");
            builder.addService(userGrpcService);
        }

        try {
            this.server = builder.build().start();
            this.running = true;
            log.info("User Service gRPC server started on port {} (tls={})",
                    server.getPort(), properties.isTlsEnabled());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start User Service gRPC server on port " + properties.getPort(), ex);
        }
    }

    static SslContext buildMtlsSslContext(GrpcServerProperties props) {
        File certChain = requireReadableFile(props.getCertChainPath(), "circleup.grpc.server.cert-chain-path");
        File privateKey = requireReadableFile(props.getPrivateKeyPath(), "circleup.grpc.server.private-key-path");
        File trustCert = requireReadableFile(props.getTrustCertPath(), "circleup.grpc.server.trust-cert-path");

        try {
            return GrpcSslContexts.forServer(certChain, privateKey)
                    .trustManager(trustCert)
                    .clientAuth(ClientAuth.REQUIRE)
                    .protocols("TLSv1.3", "TLSv1.2")
                    .build();
        } catch (SSLException ex) {
            throw new IllegalStateException("Failed to configure mTLS SSLContext for User Service gRPC server", ex);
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

    @Override
    public void stop() {
        Server current = this.server;
        this.running = false;
        if (current != null) {
            current.shutdown();
            try {
                if (!current.awaitTermination(5, TimeUnit.SECONDS)) {
                    current.shutdownNow();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                current.shutdownNow();
            }
            this.server = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
