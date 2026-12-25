package com.circleup.auth.service;

import com.circleup.auth.config.UserProfileSyncProperties;
import com.circleup.grpc.user.v1.SyncUserProfileRequest;
import com.circleup.grpc.user.v1.SyncUserProfileResponse;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserProfileSyncClientGrpcTest {

	private Server server;
	private ManagedChannel channel;

	@AfterEach
	void tearDown() {
		if (channel != null) channel.shutdownNow();
		if (server != null) server.shutdownNow();
	}

	@Test
	void syncsProfileOverGrpcWithoutForwardingUserJwt() throws Exception {
		AtomicReference<SyncUserProfileRequest> captured = new AtomicReference<>();
		String name = InProcessServerBuilder.generateName();
		server = InProcessServerBuilder.forName(name).directExecutor()
				.addService(new UserServiceGrpc.UserServiceImplBase() {
					@Override
					public void syncUserProfile(SyncUserProfileRequest req, StreamObserver<SyncUserProfileResponse> obs) {
						captured.set(req);
						obs.onNext(SyncUserProfileResponse.newBuilder().setCreated(true).setMessage("ok").build());
						obs.onCompleted();
					}
				}).build().start();
		channel = InProcessChannelBuilder.forName(name).directExecutor().build();

		UserProfileSyncProperties props = new UserProfileSyncProperties();
		props.setSyncEnabled(true);
		props.setTransport("grpc");
		props.setTimeoutMs(2000);
		UserProfileSyncClient client = new UserProfileSyncClient(props, channel);

		UUID userId = UUID.randomUUID();
		client.syncAfterRegistration(userId, "test@example.com", "Test User", null);

		assertEquals(userId.toString(), captured.get().getUserId());
		assertEquals("Test User", captured.get().getFullName());
		assertEquals("test@example.com", captured.get().getEmail());
	}

	@Test
	void bestEffortSwallowsGrpcOutage() throws Exception {
		String name = InProcessServerBuilder.generateName();
		server = InProcessServerBuilder.forName(name).directExecutor()
				.addService(new UserServiceGrpc.UserServiceImplBase() {
					@Override
					public void syncUserProfile(SyncUserProfileRequest req, StreamObserver<SyncUserProfileResponse> obs) {
						obs.onError(Status.UNAVAILABLE.withDescription("down").asRuntimeException());
					}
				}).build().start();
		channel = InProcessChannelBuilder.forName(name).directExecutor().build();

		UserProfileSyncProperties props = new UserProfileSyncProperties();
		props.setSyncEnabled(true);
		props.setTransport("grpc");
		UserProfileSyncClient client = new UserProfileSyncClient(props, channel);

		assertDoesNotThrow(() -> client.syncAfterRegistration(UUID.randomUUID(), "test@example.com", "Test User", null));
	}

	@Test
	void refusesPlaintextInProd() {
		UserProfileSyncProperties props = new UserProfileSyncProperties();
		props.setTransport("grpc");
		props.setGrpcTlsEnabled(false);
		MockEnvironment env = new MockEnvironment();
		env.setActiveProfiles("prod");
		assertThrows(IllegalStateException.class, () -> new UserProfileSyncClient(props, env));
	}
}
