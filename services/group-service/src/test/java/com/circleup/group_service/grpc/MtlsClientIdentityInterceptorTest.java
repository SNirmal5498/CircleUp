package com.circleup.group_service.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Set;

import javax.net.ssl.SSLSession;
import javax.security.auth.x500.X500Principal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.grpc.Attributes;
import io.grpc.Grpc;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.Status;

class MtlsClientIdentityInterceptorTest {

    @SuppressWarnings("unchecked")
    private ServerCall<Object, Object> mockCall(SSLSession sslSession) {
        ServerCall<Object, Object> call = mock(ServerCall.class);
        Attributes.Builder attrs = Attributes.newBuilder();
        if (sslSession != null) {
            attrs.set(Grpc.TRANSPORT_ATTR_SSL_SESSION, sslSession);
        }
        when(call.getAttributes()).thenReturn(attrs.build());
        MethodDescriptor<Object, Object> descriptor = mock(MethodDescriptor.class);
        when(descriptor.getFullMethodName()).thenReturn("circleup.group.v1.GroupService/ValidateMembership");
        when(call.getMethodDescriptor()).thenReturn(descriptor);
        return call;
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectsWhenAllowlistIsEmpty() {
        MtlsClientIdentityInterceptor interceptor = new MtlsClientIdentityInterceptor(Set.of());
        ServerCall<Object, Object> call = mockCall(null);
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);

        interceptor.interceptCall(call, new Metadata(), next);

        ArgumentCaptor<Status> statusCaptor = ArgumentCaptor.forClass(Status.class);
        verify(call).close(statusCaptor.capture(), org.mockito.ArgumentMatchers.any(Metadata.class));
        assertEquals(Status.Code.PERMISSION_DENIED, statusCaptor.getValue().getCode());
        verify(next, never()).startCall(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectsWhenSslSessionMissing() {
        MtlsClientIdentityInterceptor interceptor = new MtlsClientIdentityInterceptor(Set.of("circleup-expense"));
        ServerCall<Object, Object> call = mockCall(null);
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);

        interceptor.interceptCall(call, new Metadata(), next);

        ArgumentCaptor<Status> statusCaptor = ArgumentCaptor.forClass(Status.class);
        verify(call).close(statusCaptor.capture(), org.mockito.ArgumentMatchers.any(Metadata.class));
        assertEquals(Status.Code.UNAUTHENTICATED, statusCaptor.getValue().getCode());
        verify(next, never()).startCall(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void allowsAuthorizedSanDnsIdentity() throws Exception {
        MtlsClientIdentityInterceptor interceptor = new MtlsClientIdentityInterceptor(Set.of("circleup-expense"));
        X509Certificate cert = mock(X509Certificate.class);
        when(cert.getSubjectAlternativeNames()).thenReturn(List.of(List.of(2, "circleup-expense")));
        SSLSession session = mock(SSLSession.class);
        when(session.getPeerCertificates()).thenReturn(new Certificate[] { cert });

        ServerCall<Object, Object> call = mockCall(session);
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);
        when(next.startCall(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new ServerCall.Listener<>() {});

        assertNotNull(interceptor.interceptCall(call, new Metadata(), next));
        verify(next).startCall(org.mockito.ArgumentMatchers.eq(call), org.mockito.ArgumentMatchers.any(Metadata.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectsUnauthorizedSanDnsIdentityEvenIfTrustedByCa() throws Exception {
        MtlsClientIdentityInterceptor interceptor = new MtlsClientIdentityInterceptor(Set.of("circleup-expense"));
        X509Certificate cert = mock(X509Certificate.class);
        when(cert.getSubjectAlternativeNames()).thenReturn(List.of(List.of(2, "circleup-media")));
        SSLSession session = mock(SSLSession.class);
        when(session.getPeerCertificates()).thenReturn(new Certificate[] { cert });

        ServerCall<Object, Object> call = mockCall(session);
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);

        interceptor.interceptCall(call, new Metadata(), next);

        ArgumentCaptor<Status> statusCaptor = ArgumentCaptor.forClass(Status.class);
        verify(call).close(statusCaptor.capture(), org.mockito.ArgumentMatchers.any(Metadata.class));
        assertEquals(Status.Code.PERMISSION_DENIED, statusCaptor.getValue().getCode());
        verify(next, never()).startCall(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void extractsCnFallbackWhenNoSanEntries() throws Exception {
        X509Certificate cert = mock(X509Certificate.class);
        when(cert.getSubjectAlternativeNames()).thenReturn(null);
        when(cert.getSubjectX500Principal()).thenReturn(new X500Principal("CN=circleup-expense,O=CircleUp"));

        Set<String> identities = MtlsClientIdentityInterceptor.extractPeerIdentities(cert);
        assertTrue(identities.contains("circleup-expense"));
    }
}
