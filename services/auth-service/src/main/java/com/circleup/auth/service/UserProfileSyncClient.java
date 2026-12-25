package com.circleup.auth.service;

import com.circleup.auth.config.UserProfileSyncProperties;
import com.circleup.grpc.user.v1.SyncUserProfileRequest;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.net.ssl.SSLException;
import java.io.File;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Best-effort client that initializes a matching User Service profile after registration.
 * Supports REST fallback ({@code transport=rest}) and internal gRPC + TLS 1.2/1.3 mTLS
 * ({@code transport=grpc}). Never logs raw email addresses, tokens, or passwords, and never
 * fails registration if User Service is temporarily unavailable.
 */
@Component
public class UserProfileSyncClient {

	private static final Logger log = LoggerFactory.getLogger(UserProfileSyncClient.class);

	private final UserProfileSyncProperties properties;
	private final RestClient restClient;
	private final ManagedChannel grpcChannel;
	private final UserServiceGrpc.UserServiceBlockingStub grpcStub;
	private final boolean ownsGrpcChannel;
	private final boolean useGrpc;

	@Autowired
	public UserProfileSyncClient(UserProfileSyncProperties properties, Environment environment) {
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.useGrpc = "grpc".equalsIgnoreCase(properties.getTransport());

		int timeout = Math.max(500, properties.getTimeoutMs());
		if (this.useGrpc) {
			boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
			if (!properties.isGrpcTlsEnabled() && isProd) {
				throw new IllegalStateException("Plaintext gRPC is forbidden when the 'prod' profile is active.");
			}
			String target = properties.getGrpcTarget();
			if (target == null || target.isBlank()) {
				throw new IllegalStateException("circleup.user-service.grpc-target must not be blank");
			}
			NettyChannelBuilder builder = NettyChannelBuilder.forTarget(target.trim());
			if (properties.isGrpcTlsEnabled()) {
				builder.sslContext(buildMtlsSslContext(properties));
			} else {
				log.warn("Auth Service UserProfileSync gRPC client connecting WITHOUT TLS (non-production only)");
				builder.usePlaintext();
			}
			String authorityOverride = properties.getGrpcServerAuthorityOverride();
			if (authorityOverride != null && !authorityOverride.isBlank()) {
				builder.overrideAuthority(authorityOverride.trim());
			}
			this.grpcChannel = builder.build();
			this.grpcStub = UserServiceGrpc.newBlockingStub(this.grpcChannel);
			this.ownsGrpcChannel = true;
			this.restClient = null;
			log.info("Initialized User Service gRPC profile sync client targeting {} (tls={})",
					target.trim(), properties.isGrpcTlsEnabled());
		} else {
			SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
			factory.setConnectTimeout(timeout);
			factory.setReadTimeout(timeout);
			this.restClient = RestClient.builder()
					.requestFactory(factory)
					.baseUrl(properties.getBaseUrl())
					.build();
			this.grpcChannel = null;
			this.grpcStub = null;
			this.ownsGrpcChannel = false;
		}
	}

	/**
	 * Backwards-compatible constructor for existing unit tests using REST transport.
	 */
	public UserProfileSyncClient(UserProfileSyncProperties properties) {
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.useGrpc = false;
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		int timeout = Math.max(500, properties.getTimeoutMs());
		factory.setConnectTimeout(timeout);
		factory.setReadTimeout(timeout);
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(properties.getBaseUrl())
				.build();
		this.grpcChannel = null;
		this.grpcStub = null;
		this.ownsGrpcChannel = false;
	}

	/**
	 * Constructor for unit tests using a pre-configured gRPC {@link ManagedChannel}.
	 */
	UserProfileSyncClient(UserProfileSyncProperties properties, ManagedChannel grpcChannel) {
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.useGrpc = true;
		this.restClient = null;
		this.grpcChannel = Objects.requireNonNull(grpcChannel, "grpcChannel must not be null");
		this.grpcStub = UserServiceGrpc.newBlockingStub(grpcChannel);
		this.ownsGrpcChannel = false;
	}

	public void syncAfterRegistration(UUID userId, String email, String accessToken) {
		syncAfterRegistration(userId, email, null, accessToken);
	}

	public void syncAfterRegistration(UUID userId, String email, String requestedFullName, String accessToken) {
		if (!properties.isSyncEnabled() || userId == null || email == null || email.isBlank()) {
			return;
		}
		String fullName = requestedFullName != null && !requestedFullName.isBlank()
				? requestedFullName.trim()
				: deriveDisplayName(email);

		if (useGrpc) {
			syncViaGrpc(userId, fullName, email.trim());
			return;
		}

		if (accessToken == null || accessToken.isBlank()) {
			return;
		}
		try {
			restClient.post()
					.uri("/api/users")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of(
							"fullName", fullName,
							"email", email.trim()
					))
					.retrieve()
					.toBodilessEntity();
		} catch (RuntimeException ex) {
			log.warn("Best-effort User Service profile sync failed for userId={} ({})",
					userId, ex.getClass().getSimpleName());
		}
	}

	private void syncViaGrpc(UUID userId, String fullName, String email) {
		long timeoutMs = Math.max(500, properties.getTimeoutMs());
		try {
			grpcStub.withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
					.syncUserProfile(SyncUserProfileRequest.newBuilder()
							.setUserId(userId.toString())
							.setFullName(fullName)
							.setEmail(email)
							.build());
		} catch (StatusRuntimeException ex) {
			log.warn("Best-effort User Service gRPC profile sync failed for userId={} (status={})",
					userId, ex.getStatus().getCode());
		} catch (RuntimeException ex) {
			log.warn("Best-effort User Service gRPC profile sync failed for userId={} ({})",
					userId, ex.getClass().getSimpleName());
		}
	}

	private static SslContext buildMtlsSslContext(UserProfileSyncProperties props) {
		File certChain = requireReadableFile(props.getGrpcCertChainPath(), "circleup.user-service.grpc-cert-chain-path");
		File privateKey = requireReadableFile(props.getGrpcPrivateKeyPath(), "circleup.user-service.grpc-private-key-path");
		File trustCert = requireReadableFile(props.getGrpcTrustCertPath(), "circleup.user-service.grpc-trust-cert-path");
		try {
			return GrpcSslContexts.forClient()
					.keyManager(certChain, privateKey)
					.trustManager(trustCert)
					.protocols("TLSv1.3", "TLSv1.2")
					.build();
		} catch (SSLException ex) {
			throw new IllegalStateException("Failed to configure mTLS SSLContext for Auth Service gRPC client", ex);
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

	static String deriveDisplayName(String email) {
		String trimmed = email.trim();
		int atIndex = trimmed.indexOf('@');
		String localPart = atIndex > 0 ? trimmed.substring(0, atIndex) : trimmed;
		String cleaned = localPart.replace('.', ' ').replace('_', ' ').replace('-', ' ').trim();
		return cleaned.isEmpty() ? "CircleUp Member" : cleaned;
	}

	@PreDestroy
	public void shutdown() {
		if (ownsGrpcChannel && grpcChannel != null && !grpcChannel.isShutdown()) {
			grpcChannel.shutdown();
			try {
				if (!grpcChannel.awaitTermination(5, TimeUnit.SECONDS)) {
					grpcChannel.shutdownNow();
				}
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				grpcChannel.shutdownNow();
			}
		}
	}
}
