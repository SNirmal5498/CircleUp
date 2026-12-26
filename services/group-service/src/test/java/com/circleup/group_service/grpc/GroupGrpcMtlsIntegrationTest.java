package com.circleup.group_service.grpc;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.circleup.group_service.grpc.TestMtlsCerts.CaBundle;
import com.circleup.group_service.grpc.TestMtlsCerts.CertMaterial;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.grpc.group.v1.GroupServiceGrpc;
import com.circleup.grpc.group.v1.MembershipRequest;
import com.circleup.grpc.group.v1.MembershipResponse;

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
 * Over-the-wire Netty loopback integration tests verifying Group Service's real TLS 1.2/1.3
 * mTLS handshake, untrusted/missing client cert rejection, and SAN allowlist authorization
 * using the production {@link GrpcServerLifecycle#buildMtlsSslContext} and
 * {@link MtlsClientIdentityInterceptor}.
 */
class GroupGrpcMtlsIntegrationTest {

    @TempDir
    static Path certDir;

    private static CaBundle trustedCa;
    private static CaBundle untrustedCa;
    private static CertMaterial serverCert;
    private static CertMaterial expenseClientCert;
    private static CertMaterial mediaClientCert;
    private static CertMaterial callClientCert;
    private static CertMaterial authClientCert;
    private static CertMaterial untrustedExpenseCert;

    private GroupMembershipRepository membershipRepository;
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
                certDir, trustedCa, "group-server", "circleup-group",
                "dns:circleup-group,dns:localhost", "serverAuth,clientAuth");
        expenseClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "expense-client", "circleup-expense",
                "dns:circleup-expense", "clientAuth");
        mediaClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "media-client", "circleup-media",
                "dns:circleup-media", "clientAuth");
        callClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "call-client", "circleup-call",
                "dns:circleup-call", "clientAuth");
        authClientCert = TestMtlsCerts.issueLeaf(
                certDir, trustedCa, "auth-client", "circleup-auth",
                "dns:circleup-auth", "clientAuth");
        untrustedExpenseCert = TestMtlsCerts.issueLeaf(
                certDir, untrustedCa, "untrusted-expense-client", "circleup-expense",
                "dns:circleup-expense", "clientAuth");
    }

    @BeforeEach
    void startServer() throws Exception {
        negotiatedProtocol.set(null);
        transportReady.set(false);
        rpcReceived.set(false);
        membershipRepository = mock(GroupMembershipRepository.class);

        GrpcServerProperties props = new GrpcServerProperties();
        props.setEnabled(true);
        props.setTlsEnabled(true);
        props.setCertChainPath(serverCert.certPem().toString());
        props.setPrivateKeyPath(serverCert.keyPem().toString());
        props.setTrustCertPath(trustedCa.certPem().toString());
        // Preserve default production allowlist: circleup-expense,circleup-media,circleup-call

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
                        new GroupGrpcService(membershipRepository),
                        new MtlsClientIdentityInterceptor(props.parsedAllowedClientIdentities()),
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
                .overrideAuthority("circleup-group")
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

    private static GroupServiceGrpc.GroupServiceBlockingStub stub(ManagedChannel channel) {
        return GroupServiceGrpc.newBlockingStub(channel).withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static CertMaterial certForIdentity(String identity) {
        return switch (identity) {
            case "circleup-expense" -> expenseClientCert;
            case "circleup-media" -> mediaClientCert;
            case "circleup-call" -> callClientCert;
            default -> throw new IllegalArgumentException("Unexpected identity: " + identity);
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"circleup-expense", "circleup-media", "circleup-call"})
    void authorizedClientsValidateMembershipOverMtls(String identity) throws Exception {
        String groupId = UUID.randomUUID().toString();
        String memberId = UUID.randomUUID().toString();
        String outsiderId = UUID.randomUUID().toString();
        when(membershipRepository.existsByGroupIdAndUserId(groupId, memberId)).thenReturn(true);
        when(membershipRepository.existsByGroupIdAndUserId(groupId, outsiderId)).thenReturn(false);

        ManagedChannel channel = openChannel(certForIdentity(identity));
        try {
            MembershipResponse memberResp = stub(channel).validateMembership(MembershipRequest.newBuilder()
                    .setGroupId(groupId)
                    .setUserId(memberId)
                    .build());
            assertTrue(memberResp.getIsMember());
            assertEquals("User is a member of the group.", memberResp.getMessage());

            MembershipResponse outsiderResp = stub(channel).validateMembership(MembershipRequest.newBuilder()
                    .setGroupId(groupId)
                    .setUserId(outsiderId)
                    .build());
            assertFalse(outsiderResp.getIsMember());
            assertEquals("User is not a member of the group.", outsiderResp.getMessage());

            StatusRuntimeException invalidArg = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).validateMembership(MembershipRequest.newBuilder()
                            .setGroupId(groupId)
                            .setUserId("invalid-uuid")
                            .build()));
            assertEquals(Status.Code.INVALID_ARGUMENT, invalidArg.getStatus().getCode());
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void trustedCaClientWithUnauthorizedSanIsRejectedWithPermissionDenied() throws Exception {
        String groupId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(authClientCert);
        try {
            StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).validateMembership(MembershipRequest.newBuilder()
                            .setGroupId(groupId)
                            .setUserId(userId)
                            .build()));
            assertEquals(Status.Code.PERMISSION_DENIED, ex.getStatus().getCode());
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
        verifyNoInteractions(membershipRepository);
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
        String groupId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(null);
        try {
            StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).validateMembership(MembershipRequest.newBuilder()
                            .setGroupId(groupId)
                            .setUserId(userId)
                            .build()));
            assertTlsHandshakeRejected(ex);
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void clientWithUntrustedCertificateIsRejectedDuringTlsHandshake() throws Exception {
        String groupId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        ManagedChannel channel = openChannel(untrustedExpenseCert);
        try {
            StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                    () -> stub(channel).validateMembership(MembershipRequest.newBuilder()
                            .setGroupId(groupId)
                            .setUserId(userId)
                            .build()));
            assertTlsHandshakeRejected(ex);
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void negotiatesTls12SuccessfullyOverMtls() throws Exception {
        String groupId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        when(membershipRepository.existsByGroupIdAndUserId(groupId, userId)).thenReturn(true);

        ManagedChannel channel = openChannel(expenseClientCert, "TLSv1.2");
        try {
            assertTrue(stub(channel).validateMembership(MembershipRequest.newBuilder()
                    .setGroupId(groupId)
                    .setUserId(userId)
                    .build()).getIsMember());
            assertEquals("TLSv1.2", negotiatedProtocol.get());
        } finally {
            closeChannel(channel);
        }
    }

    @Test
    void negotiatesTls13SuccessfullyOverMtls() throws Exception {
        String groupId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        when(membershipRepository.existsByGroupIdAndUserId(groupId, userId)).thenReturn(true);

        ManagedChannel channel = openChannel(expenseClientCert, "TLSv1.3");
        try {
            assertTrue(stub(channel).validateMembership(MembershipRequest.newBuilder()
                    .setGroupId(groupId)
                    .setUserId(userId)
                    .build()).getIsMember());
            assertEquals("TLSv1.3", negotiatedProtocol.get());
        } finally {
            closeChannel(channel);
        }
    }
}
