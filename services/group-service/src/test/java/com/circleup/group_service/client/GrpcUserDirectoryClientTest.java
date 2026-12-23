package com.circleup.group_service.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import com.circleup.group_service.exception.UserServiceUnavailableException;
import com.circleup.grpc.user.v1.BatchUsersRequest;
import com.circleup.grpc.user.v1.BatchUsersResponse;
import com.circleup.grpc.user.v1.UserExistsRequest;
import com.circleup.grpc.user.v1.UserExistsResponse;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import com.circleup.grpc.user.v1.UserSummary;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;

class GrpcUserDirectoryClientTest {

    private Server server;
    private ManagedChannel channel;

    @AfterEach
    void tearDown() {
        if (channel != null) channel.shutdownNow();
        if (server != null) server.shutdownNow();
    }

    private GrpcUserDirectoryClient createClient(UserServiceGrpc.UserServiceImplBase impl, Duration deadline) throws Exception {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).directExecutor().addService(impl).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        return new GrpcUserDirectoryClient(channel, deadline);
    }

    @Test
    void userExistsReturnsTrueAndFalse() throws Exception {
        String existing = UUID.randomUUID().toString();
        GrpcUserDirectoryClient client = createClient(new UserServiceGrpc.UserServiceImplBase() {
            @Override
            public void checkUserExists(UserExistsRequest req, StreamObserver<UserExistsResponse> obs) {
                obs.onNext(UserExistsResponse.newBuilder().setExists(existing.equals(req.getUserId())).build());
                obs.onCompleted();
            }
        }, Duration.ofSeconds(2));

        assertTrue(client.userExists(existing));
        assertFalse(client.userExists(UUID.randomUUID().toString()));
    }

    @Test
    void userExistsFailsClosedOnUnavailable() throws Exception {
        GrpcUserDirectoryClient client = createClient(new UserServiceGrpc.UserServiceImplBase() {
            @Override
            public void checkUserExists(UserExistsRequest req, StreamObserver<UserExistsResponse> obs) {
                obs.onError(Status.UNAVAILABLE.withDescription("down").asRuntimeException());
            }
        }, Duration.ofSeconds(2));

        assertThrows(UserServiceUnavailableException.class, () -> client.userExists(UUID.randomUUID().toString()));
    }

    @Test
    void findDisplayNamesByUserIdsReturnsMapAndDegradesGracefully() throws Exception {
        String id = UUID.randomUUID().toString();
        GrpcUserDirectoryClient okClient = createClient(new UserServiceGrpc.UserServiceImplBase() {
            @Override
            public void getUsersByIds(BatchUsersRequest req, StreamObserver<BatchUsersResponse> obs) {
                obs.onNext(BatchUsersResponse.newBuilder()
                        .addUsers(UserSummary.newBuilder().setUserId(id).setFullName("Priya R").build())
                        .build());
                obs.onCompleted();
            }
        }, Duration.ofSeconds(2));

        Map<String, String> names = okClient.findDisplayNamesByUserIds(List.of(id));
        assertEquals("Priya R", names.get(id));

        tearDown();
        GrpcUserDirectoryClient downClient = createClient(new UserServiceGrpc.UserServiceImplBase() {
            @Override
            public void getUsersByIds(BatchUsersRequest req, StreamObserver<BatchUsersResponse> obs) {
                obs.onError(Status.UNAVAILABLE.withDescription("down").asRuntimeException());
            }
        }, Duration.ofSeconds(2));
        assertTrue(downClient.findDisplayNamesByUserIds(List.of(id)).isEmpty());
    }

    @Test
    void refusesPlaintextInProd() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new GrpcUserDirectoryClient(
                "circleup-user:9091", false, "", "", "", "", Duration.ofSeconds(3), env));
    }
}
