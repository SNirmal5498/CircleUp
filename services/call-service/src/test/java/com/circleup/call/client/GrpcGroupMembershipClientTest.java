package com.circleup.call.client;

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
		if (channel != null) channel.shutdownNow();
		if (server != null) server.shutdownNow();
	}

	private GrpcGroupMembershipClient createClient(GroupServiceGrpc.GroupServiceImplBase impl, Duration deadline) throws Exception {
		String serverName = InProcessServerBuilder.generateName();
		server = InProcessServerBuilder.forName(serverName).directExecutor().addService(impl).build().start();
		channel = InProcessChannelBuilder.forName(serverName).directExecutor().build();
		return new GrpcGroupMembershipClient(channel, deadline);
	}

	@Test
	void returnsTrueAndFalse() throws Exception {
		GrpcGroupMembershipClient yes = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest req, StreamObserver<MembershipResponse> obs) {
				obs.onNext(MembershipResponse.newBuilder().setIsMember(true).build());
				obs.onCompleted();
			}
		}, Duration.ofSeconds(2));
		assertTrue(yes.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));

		tearDown();
		GrpcGroupMembershipClient no = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest req, StreamObserver<MembershipResponse> obs) {
				obs.onNext(MembershipResponse.newBuilder().setIsMember(false).build());
				obs.onCompleted();
			}
		}, Duration.ofSeconds(2));
		assertFalse(no.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void failsClosedOnUnavailableAndDeadlineExceeded() throws Exception {
		GrpcGroupMembershipClient down = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest req, StreamObserver<MembershipResponse> obs) {
				obs.onError(Status.UNAVAILABLE.asRuntimeException());
			}
		}, Duration.ofSeconds(2));
		assertThrows(GroupMembershipUnavailableException.class,
				() -> down.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));

		tearDown();
		GrpcGroupMembershipClient slow = createClient(new GroupServiceGrpc.GroupServiceImplBase() {
			@Override
			public void validateMembership(MembershipRequest req, StreamObserver<MembershipResponse> obs) {
				try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
				obs.onNext(MembershipResponse.newBuilder().setIsMember(true).build());
				obs.onCompleted();
			}
		}, Duration.ofMillis(40));
		assertThrows(GroupMembershipUnavailableException.class,
				() -> slow.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
	}

	@Test
	void refusesPlaintextInProdAndMissingCerts() {
		GrpcClientProperties plaintext = new GrpcClientProperties();
		plaintext.setTlsEnabled(false);
		MockEnvironment prod = new MockEnvironment();
		prod.setActiveProfiles("prod");
		assertThrows(IllegalStateException.class, () -> new GrpcGroupMembershipClient(plaintext, prod));

		GrpcClientProperties tlsNoCerts = new GrpcClientProperties();
		tlsNoCerts.setTlsEnabled(true);
		assertThrows(IllegalStateException.class, () -> new GrpcGroupMembershipClient(tlsNoCerts, new MockEnvironment()));
	}
}
