package com.circleup.user_service.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.net.ssl.SSLSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.circleup.grpc.user.v1.BatchUsersRequest;
import com.circleup.grpc.user.v1.BatchUsersResponse;
import com.circleup.grpc.user.v1.SyncUserProfileRequest;
import com.circleup.grpc.user.v1.SyncUserProfileResponse;
import com.circleup.grpc.user.v1.UserExistsRequest;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserSearchResultDTO;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.repository.UserRepository;
import com.circleup.user_service.service.UserService;

import io.grpc.Attributes;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;

class UserGrpcServiceTest {

    private UserRepository userRepository;
    private UserService userService;
    private Server server;
    private ManagedChannel channel;
    private UserServiceGrpc.UserServiceBlockingStub stub;

    @BeforeEach
    void setUp() throws Exception {
        userRepository = mock(UserRepository.class);
        userService = mock(UserService.class);
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(new UserGrpcService(userRepository, userService))
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        stub = UserServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void tearDown() {
        if (channel != null) channel.shutdownNow();
        if (server != null) server.shutdownNow();
    }

    @Test
    void checkUserExistsReturnsTrueAndFalse() {
        String id = UUID.randomUUID().toString();
        when(userRepository.existsById(id)).thenReturn(true);
        assertTrue(stub.checkUserExists(UserExistsRequest.newBuilder().setUserId(id).build()).getExists());

        String missing = UUID.randomUUID().toString();
        when(userRepository.existsById(missing)).thenReturn(false);
        assertFalse(stub.checkUserExists(UserExistsRequest.newBuilder().setUserId(missing).build()).getExists());
    }

    @Test
    void checkUserExistsRejectsInvalidUuid() {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> stub.checkUserExists(UserExistsRequest.newBuilder().setUserId("bad").build()));
        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
    }

    @Test
    void getUsersByIdsReturnsSummariesWithoutEmail() {
        String id = UUID.randomUUID().toString();
        when(userService.getUsersByIds(List.of(id)))
                .thenReturn(List.of(new UserSearchResultDTO(id, "Nirmal S", "nirmal@example.com", "/img.png")));
        BatchUsersResponse resp = stub.getUsersByIds(BatchUsersRequest.newBuilder().addUserIds(id).build());
        assertEquals(1, resp.getUsersCount());
        assertEquals(id, resp.getUsers(0).getUserId());
        assertEquals("Nirmal S", resp.getUsers(0).getFullName());
        assertEquals("/img.png", resp.getUsers(0).getProfileImage());
    }

    @Test
    void syncUserProfileIsIdempotent() {
        String id = UUID.randomUUID().toString();
        SyncUserProfileRequest req = SyncUserProfileRequest.newBuilder()
                .setUserId(id).setFullName("New User").setEmail("new@example.com").build();
        SyncUserProfileResponse created = stub.syncUserProfile(req);
        assertTrue(created.getCreated());

        when(userService.createUser(eq(id), any(UserCreateRequestDTO.class)))
                .thenThrow(new UserAlreadyExistsException(id));
        SyncUserProfileResponse duplicate = stub.syncUserProfile(req);
        assertFalse(duplicate.getCreated());
    }

    @Test
    @SuppressWarnings("unchecked")
    void interceptorEnforcesMethodLevelIdentitySeparation() throws Exception {
        MtlsClientIdentityInterceptor interceptor = new MtlsClientIdentityInterceptor(
                Set.of("circleup-group"), Set.of("circleup-auth"));

        // circleup-group denied on SyncUserProfile
        ServerCall<Object, Object> syncCall = mockCall("circleup.user.v1.UserService/SyncUserProfile", "circleup-group");
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);
        interceptor.interceptCall(syncCall, new Metadata(), next);
        ArgumentCaptor<Status> status = ArgumentCaptor.forClass(Status.class);
        verify(syncCall).close(status.capture(), any(Metadata.class));
        assertEquals(Status.Code.PERMISSION_DENIED, status.getValue().getCode());
        verify(next, never()).startCall(any(), any());

        // circleup-auth allowed on SyncUserProfile
        ServerCall<Object, Object> authSyncCall = mockCall("circleup.user.v1.UserService/SyncUserProfile", "circleup-auth");
        ServerCallHandler<Object, Object> okNext = mock(ServerCallHandler.class);
        when(okNext.startCall(any(), any())).thenReturn(new ServerCall.Listener<>() {});
        interceptor.interceptCall(authSyncCall, new Metadata(), okNext);
        verify(okNext).startCall(eq(authSyncCall), any(Metadata.class));
    }

    @SuppressWarnings("unchecked")
    private ServerCall<Object, Object> mockCall(String methodName, String sanDns) throws Exception {
        X509Certificate cert = mock(X509Certificate.class);
        when(cert.getSubjectAlternativeNames()).thenReturn(List.of(List.of(2, sanDns)));
        SSLSession session = mock(SSLSession.class);
        when(session.getPeerCertificates()).thenReturn(new Certificate[] { cert });
        ServerCall<Object, Object> call = mock(ServerCall.class);
        when(call.getAttributes()).thenReturn(Attributes.newBuilder().set(Grpc.TRANSPORT_ATTR_SSL_SESSION, session).build());
        MethodDescriptor<Object, Object> descriptor = mock(MethodDescriptor.class);
        when(descriptor.getFullMethodName()).thenReturn(methodName);
        when(call.getMethodDescriptor()).thenReturn(descriptor);
        return call;
    }
}
