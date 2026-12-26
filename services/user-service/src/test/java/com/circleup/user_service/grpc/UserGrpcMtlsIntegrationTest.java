package com.circleup.user_service.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.circleup.grpc.user.v1.BatchUsersRequest;
import com.circleup.grpc.user.v1.BatchUsersResponse;
import com.circleup.grpc.user.v1.SyncUserProfileRequest;
import com.circleup.grpc.user.v1.SyncUserProfileResponse;
import com.circleup.grpc.user.v1.UserExistsRequest;
import com.circleup.grpc.user.v1.UserExistsResponse;
import com.circleup.grpc.user.v1.UserServiceGrpc;
import com.circleup.user_service.dto.UserSearchResultDTO;
import com.circleup.user_service.grpc.TestMtlsCerts.CaBundle;
import com.circleup.user_service.grpc.TestMtlsCerts.CertMaterial;
import com.circleup.user_service.repository.UserRepository;
import com.circleup.user_service.service.UserService;

import io.grpc.Attributes;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.ServerTransportFilter;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;

/**
 * Over-the-wire Netty loopback integration tests verifying User Service's real TLS 1.2/1.3
 * mTLS handshake, untrusted/missing client cert rejection, and method-level SAN authorization
 * using the production {@link GrpcServerLifecycle#buildMtlsSslContext} and
 * {@link MtlsClientIdentityInterceptor}.
 */
class UserGrpcMtlsIntegrationTest {

    @TempDir
    static Path certDir;

    private static CaBundle trustedCa;
    private static CaBundle untrustedCa;
    private static CertMaterial serverCert;
    private static CertMaterial groupClientCert;
    private static CertMaterial authClientCert;
    private static CertMaterial expenseClientCert;
    private static CertMaterial untrustedGroupCert;

    private UserRepository userRepository;
    private UserService userService;
    private Server server;
    private int port;
    private final AtomicReference<String> negotiatedProtocol = new AtomicReference<>();
    private final AtomicBoolean transportReady = new AtomicBoolean(false);
    private final AtomicBoolean rpcReceived = new AtomicBoolean(false);

    @BeforeAll
    static void generateCertificates() throws Exception {
        trustedCa = TestMtlsCerts.createCa(certDir, "trusted-ca", "CircleUp-Test-CA");
        untrustedCa = TestMtlsCerts.createCa(certDir, "untrusted-ca", "Untrusted-Test-CA");
        serverCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "user-server", "circleup-user",
                "dns:circleup-user,dns:localhost", "serverAuth");
        groupClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "group-client", "circleup-group",
                "dns:circleup-group", "clientAuth");
        authClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "auth-client", "circleup-auth",
                "dns:circleup-auth", "clientAuth");
        expenseClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "expense-client", "circleup-expense",
                "dns:circleup-expense", "clientAuth");
        untrustedGroupCert = TestMtlsCerts.issueLeaf(
                certDir, untrustedCa, "untrusted-group-client", "circleup-group",
                "dns:circleup-group", "clientAuth");
    }

    @BeforeEach
    void startServer() throws Exception {
        negotiatedProtocol.set(null);
        transportReady.set(false);
        rpcReceived.set(false);
        userRepository = mock(UserRepository.class);
        userService = mock(UserService.class);

        GrpcServerProperties props = new GrpcServerProperties();
        props.setEnabled(true);
        props.setTlsEnabled(true);
        props.setCertChainPath(serverCert.certPem().toString());
        props.setPrivateKeyPath(serverCert.keyPem().toString());
        props.setTrustCertPath(trustedCa.certPem().toString());
        // Preserve default production allowlists: directory=circleup-group, sync=circleup-auth

        SslContext serverSsl = GrpcServerLifecycle.buildMtlsSslContext(props);
        ServerInterceptor protocolCapture = new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call,
                    Metadata headers,
                    ServerCallHandler<ReqT, RespT> next) {
                rpcReceived.set(true);
                SSLSession session = call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION);
                if (session != null) {
                    negotiatedProtocol.set(session.getProtocol());
                }
                return next.startCall(call, headers);
            }
        };

        server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .sslContext(serverSsl)
                .addTransportFilter(new ServerTransportFilter() {
                    @Override
                    public Attributes transportReady(Attributes transportAttrs) {
                        transportReady.set(true);
                        return super.transportReady(transportAttrs);
                    }
                })
                .addService(ServerInterceptors.intercept(
                        new UserGrpcService(userRepository, userService),
                        new MtlsClientIdentityInterceptor(
                                props.parsedAllowedDirectoryClients(),
                                props.parsedAllowedSyncClients()),
                        protocolCapture))
                .build()
                .start();
        port = server.getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.shutdownNow();
            try {
                server.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private ManagedChannel openChannel(CertMaterial clientCert, String... protocols) throws Exception {
        var sslBuilder = GrpcSslContexts.forClient()
                .trustManager(trustedCa.certPem().toFile());
        if (clientCert != null) {
            sslBuilder.keyManager(clientCert.certPem().toFile(), clientCert.keyPem().toFile());
        }
        if (protocols != null && protocols.length > 0) {
            sslBuilder.protocols(protocols);
        } else {
            sslBuilder.protocols("TLSv1.3", "TLSv1.2");
        }
        return NettyChannelBuilder.forAddress("127.0.0.1", port)
                .sslContext(sslBuilder.build())
                .overrideAuthority("circleup-user")
                .build();
    }

    private static void closeChannel(ManagedChannel channel) {
        if (channel != null) {
            channel.shutdownNow();
            try {
                channel.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static UserServiceGrpc.UserServiceBlockingStub stub(ManagedChannel channel) {
        return UserServiceGrpc.newBlockingStub(channel).withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    @Test
    void groupClientCanCallDirectoryRpcsOverMtlsAndIsDeniedSyncUserProfile() throws Exception {
        String userId = UUID.randomUUID().toString();
        String missingId = UUID.randomUUID().toString();
        when(userRepository.existsById(userId)).thenReturn(true);
        when(userRepository.existsById(missingId)).thenReturn(false);
        when(userService.getUsersByIds(List.of(userId)))
                .thenReturn(List.of(new UserSearchResultDTO(userId, "Alice Test", "alice@example.test", "/avatar.png")));

        ManagedChannel channel = openChannel(groupClientCert);
        try {
            UserExistsResponse exists = stub(channel).checkUserExists(
                    UserExistsRequest.newBuilder().setUserId(userId).build());
            assertTrue(exists.getExists());

            UserExistsResponse missing = stub(channel).checkUserExists(
                    UserExistsRequest.newBuilder().setUserId(missingId).build());
            assertFalse(missing.getExists());

            BatchUsersResponse batch = stub(channel).getUsersByIds(
                    BatchUsersRequest.newBuilder().addUserIds(userId).build());
            assertEquals(1, batch.getUsersCount());
            assertEquals(userId, batch.getUsers(0).getUserId());
            assertEquals("Alice Test", batch.getUsers(0).getFullName());
            assertEquals("/avatar.png", batch.getUsers(0).getProfileImage());

            StatusRuntimeException invalidArg = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId("not-a-uuid").build()));
            assertEquals(Status.Code.INVALID_ARGUMENT, invalidArg.getStatus().getCode());

            StatusRuntimeException denied = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).syncUserProfile(SyncUserProfileRequest.newBuilder()
                            .setUserId(userId)
                            .setFullName("Alice Test")
                            .setEmail("alice@example.test")
                            .build()));
            assertEquals(Status.Code.PERMISSION_DENIED, denied.getStatus().getCode());
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void authClientCanCallSyncUserProfileOverMtlsAndIsDeniedDirectoryRpcs() throws Exception {
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(authClientCert);
        try {
            SyncUserProfileResponse synced = stub(channel).syncUserProfile(SyncUserProfileRequest.newBuilder()
                    .setUserId(userId)
                    .setFullName("Synced User")
                    .setEmail("sync@example.test")
                    .build());
            assertTrue(synced.getCreated());
            assertEquals("User profile created.", synced.getMessage());

            StatusRuntimeException existsDenied = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()));
            assertEquals(Status.Code.PERMISSION_DENIED, existsDenied.getStatus().getCode());

            StatusRuntimeException batchDenied = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).getUsersByIds(BatchUsersRequest.newBuilder().addUserIds(userId).build()));
            assertEquals(Status.Code.PERMISSION_DENIED, batchDenied.getStatus().getCode());
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void trustedCaClientWithUnauthorizedSanIsRejectedOnAllRpcs() throws Exception {
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(expenseClientCert);
        try {
            assertEquals(Status.Code.PERMISSION_DENIED, assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()))
                    .getStatus().getCode());
            assertEquals(Status.Code.PERMISSION_DENIED, assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).getUsersByIds(BatchUsersRequest.newBuilder().addUserIds(userId).build()))
                    .getStatus().getCode());
            assertEquals(Status.Code.PERMISSION_DENIED, assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).syncUserProfile(SyncUserProfileRequest.newBuilder()
                            .setUserId(userId)
                            .setFullName("Unauthorized")
                            .setEmail("unauth@example.test")
                            .build()))
                    .getStatus().getCode());
        } finally {
            closeChannel(channel);
        }
    }

    private void assertTlsHandshakeRejected(StatusRuntimeException ex) {
        assertEquals(Status.Code.UNAVAILABLE, ex.getStatus().getCode());
        assertTrue(
                hasCauseInChain(ex, SSLException.class),
                () -> "Expected SSLException in cause chain (covers JDK SSLHandshakeException and Netty OpenSslException), got status="
                        + ex.getStatus() + ", causes=" + describeCauseChain(ex));
        assertFalse(transportReady.get(), "Server transport must not become ready after a rejected TLS handshake");
        assertFalse(rpcReceived.get(), "Server must not receive an RPC after a rejected TLS handshake");
        assertNull(negotiatedProtocol.get(), "Negotiated TLS protocol must remain unset after a rejected TLS handshake");
        verifyNoInteractions(userRepository, userService);
    }

    private static boolean hasCauseInChain(StatusRuntimeException ex, Class<? extends Throwable> targetType) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        return containsCause(ex, targetType, visited)
                || containsCause(ex.getStatus().getCause(), targetType, visited);
    }

    private static boolean containsCause(Throwable current, Class<? extends Throwable> targetType, Set<Throwable> visited) {
        Throwable cursor = current;
        while (cursor != null && visited.add(cursor)) {
            if (targetType.isInstance(cursor)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static String describeCauseChain(StatusRuntimeException ex) {
        StringBuilder sb = new StringBuilder();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        appendCauses(ex, sb, visited);
        appendCauses(ex.getStatus().getCause(), sb, visited);
        return sb.toString();
    }

    private static void appendCauses(Throwable start, StringBuilder sb, Set<Throwable> visited) {
        Throwable cursor = start;
        while (cursor != null && visited.add(cursor)) {
            if (sb.length() > 0) {
                sb.append(" -> ");
            }
            sb.append(cursor.getClass().getName()).append(": ").append(cursor.getMessage());
            cursor = cursor.getCause();
        }
    }

    @Test
    void clientWithoutCertificateIsRejectedDuringTlsHandshake() throws Exception {
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(null);
        try {
            StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()));
            assertTlsHandshakeRejected(ex);
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void clientWithUntrustedCertificateIsRejectedDuringTlsHandshake() throws Exception {
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(untrustedGroupCert);
        try {
            StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()));
            assertTlsHandshakeRejected(ex);
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void negotiatesTls12SuccessfullyOverMtls() throws Exception {
        String userId = UUID.randomUUID().toString();
        when(userRepository.existsById(userId)).thenReturn(true);

        ManagedChannel channel = openChannel(groupClientCert, "TLSv1.2");
        try {
            assertTrue(stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()).getExists());
            assertEquals("TLSv1.2", negotiatedProtocol.get());
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void negotiatesTls13SuccessfullyOverMtls() throws Exception {
        String userId = UUID.randomUUID().toString();
        when(userRepository.existsById(userId)).thenReturn(true);

        ManagedChannel channel = openChannel(groupClientCert, "TLSv1.3");
        try {
            assertTrue(stub(channel).checkUserExists(UserExistsRequest.newBuilder().setUserId(userId).build()).getExists());
            assertEquals("TLSv1.3", negotiatedProtocol.get());
        } finally {
            closeChannel(channel);
        }
    }
}
