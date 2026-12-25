package com.circleup.media.client;

import com.circleup.grpc.group.v1.GroupServiceGrpc;
import com.circleup.grpc.group.v1.MembershipRequest;
import com.circleup.grpc.group.v1.MembershipResponse;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrpcGroupMembershipClientTest {

	private Server server;
	private ManagedChannel channel;

	@AfterEach
	void tearDown() {
		if (channel != null) {
			channel.shutdownNow();
		}
		if (server != null) {
			server.shutdownNow();
		}
	}

	private GrpcGroupMembershipClient createClient(GroupServiceGrpc.GroupServiceImplBase impl, Duration deadline) throws Exception {
		String serverName = InProcessServerBuilder.generateName();
		server = InProcessServerBuilder.forName(serverName)
				.directExecutor()
				.addService(impl)
				.build()
				.start();
		channel = InProcessChannelBuilder.forName(serverName)
				.directExecutor()
				.build();
		return new GrpcGroupMembershipClient(channel, deadline);
	}

	@Test
	void returnsTrueWhenMember() throws Exception {
		GrpcGroupMembershipClient client = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest request, StreamObserver<MembershipResponse> responseObserver) {
				responseObserver.onNext(MembershipResponse.newBuilder().setIsMember(true).setMessage("OK").build());
				responseObserver.onCompleted();
			}
		}, Duration.ofSeconds(2));

		assertTrue(client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void returnsFalseWhenNotMember() throws Exception {
		GrpcGroupMembershipClient client = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest request, StreamObserver<MembershipResponse> responseObserver) {
				responseObserver.onNext(MembershipResponse.newBuilder().setIsMember(false).setMessage("Not a member").build());
				responseObserver.onCompleted();
			}
		}, Duration.ofSeconds(2));

		assertFalse(client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void failsClosedOnUnavailable() throws Exception {
		GrpcGroupMembershipClient client = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest request, StreamObserver<MembershipResponse> responseObserver) {
				responseObserver.onError(Status.UNAVAILABLE.withDescription("down").asRuntimeException());
			}
		}, Duration.ofSeconds(2));

		assertThrows(GroupMembershipUnavailableException.class,
				() -> client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void failsClosedOnPermissionDenied() throws Exception {
		GrpcGroupMembershipClient client = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest request, StreamObserver<MembershipResponse> responseObserver) {
				responseObserver.onError(Status.PERMISSION_DENIED.withDescription("unauthorized san").asRuntimeException());
			}
		}, Duration.ofSeconds(2));

		assertThrows(GroupMembershipUnavailableException.class,
				() -> client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void failsClosedOnDeadlineExceeded() throws Exception {
		GrpcGroupMembershipClient client = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest request, StreamObserver<MembershipResponse> responseObserver) {
				try {
					Thread.sleep(250);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				responseObserver.onNext(MembershipResponse.newBuilder().setIsMember(true).build());
				responseObserver.onCompleted();
			}
		}, Duration.ofMillis(50));

		assertThrows(GroupMembershipUnavailableException.class,
				() -> client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void refusesPlaintextInProdProfile() {
		GrpcClientProperties props = new GrpcClientProperties();
		props.setTlsEnabled(false);
		MockEnvironment env = new MockEnvironment().withProperty("dummy", "1");
		env.setActiveProfiles("prod");

		assertThrows(IllegalStateException.class, () -> new GrpcGroupMembershipClient(props, env));
	}

	@Test
	void failsFastWhenTlsCertPathsMissing() {
		GrpcClientProperties props = new GrpcClientProperties();
		props.setTlsEnabled(true);
		MockEnvironment env = new MockEnvironment();

		assertThrows(IllegalStateException.class, () -> new GrpcGroupMembershipClient(props, env));
	}
}
