package com.circleup.user_service.grpc;

import java.security.cert.Certificate;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.grpc.Grpc;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;

/**
 * Enforces explicit method-level mTLS client service identity allowlists on User Service gRPC RPCs:
 * - {@code CheckUserExists} / {@code GetUsersByIds}: directory allowlist (default: {@code circleup-group})
 * - {@code SyncUserProfile}: sync allowlist (default: {@code circleup-auth})
 */
public class MtlsClientIdentityInterceptor implements ServerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(MtlsClientIdentityInterceptor.class);
    private static final int SAN_DNS_TYPE = 2;
    private static final String SYNC_PROFILE_METHOD = "circleup.user.v1.UserService/SyncUserProfile";

    private final Set<String> allowedDirectoryClients;
    private final Set<String> allowedSyncClients;

    public MtlsClientIdentityInterceptor(Set<String> allowedDirectoryClients, Set<String> allowedSyncClients) {
        this.allowedDirectoryClients = allowedDirectoryClients != null ? Set.copyOf(allowedDirectoryClients) : Set.of();
        this.allowedSyncClients = allowedSyncClients != null ? Set.copyOf(allowedSyncClients) : Set.of();
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {
        String methodName = call.getMethodDescriptor().getFullMethodName();
        Set<String> requiredAllowlist = SYNC_PROFILE_METHOD.equals(methodName)
                ? allowedSyncClients
                : allowedDirectoryClients;

        if (requiredAllowlist.isEmpty()) {
            log.warn("Rejected gRPC call because allowlist is empty (method={})", methodName);
            call.close(Status.PERMISSION_DENIED.withDescription("Client identity is not authorized."), new Metadata());
            return new ServerCall.Listener<>() {
            };
        }

        SSLSession sslSession = call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION);
        if (sslSession == null) {
            log.warn("Rejected gRPC call without TLS/mTLS SSLSession (method={})", methodName);
            call.close(Status.UNAUTHENTICATED.withDescription("Mutual TLS client certificate is required."), new Metadata());
            return new ServerCall.Listener<>() {
            };
        }

        X509Certificate leafCert = extractLeafCertificate(sslSession);
        if (leafCert == null) {
            log.warn("Rejected gRPC call because peer X.509 certificate could not be verified (method={})", methodName);
            call.close(Status.UNAUTHENTICATED.withDescription("Valid mTLS client certificate is required."), new Metadata());
            return new ServerCall.Listener<>() {
            };
        }

        Set<String> peerIdentities = extractPeerIdentities(leafCert);
        boolean authorized = peerIdentities.stream().anyMatch(requiredAllowlist::contains);
        if (!authorized) {
            log.warn("Rejected unauthorized gRPC client identities={} (method={})", peerIdentities, methodName);
            call.close(Status.PERMISSION_DENIED.withDescription("Client service identity is not authorized."), new Metadata());
            return new ServerCall.Listener<>() {
            };
        }

        return next.startCall(call, headers);
    }

    private static X509Certificate extractLeafCertificate(SSLSession sslSession) {
        try {
            Certificate[] certs = sslSession.getPeerCertificates();
            if (certs != null && certs.length > 0 && certs[0] instanceof X509Certificate x509) {
                return x509;
            }
        } catch (SSLPeerUnverifiedException ex) {
            return null;
        }
        return null;
    }

    static Set<String> extractPeerIdentities(X509Certificate certificate) {
        Set<String> identities = new HashSet<>();
        try {
            Collection<List<?>> altNames = certificate.getSubjectAlternativeNames();
            if (altNames != null) {
                for (List<?> entry : altNames) {
                    if (entry != null && entry.size() >= 2
                            && Integer.valueOf(SAN_DNS_TYPE).equals(entry.get(0))
                            && entry.get(1) instanceof String dnsName
                            && !dnsName.isBlank()) {
                        identities.add(dnsName.trim());
                    }
                }
            }
        } catch (CertificateParsingException ex) {
            // Fall through to CN extraction below
        }

        if (identities.isEmpty() && certificate.getSubjectX500Principal() != null) {
            String dn = certificate.getSubjectX500Principal().getName();
            for (String part : dn.split(",")) {
                String trimmed = part.trim();
                if (trimmed.regionMatches(true, 0, "CN=", 0, 3)) {
                    String cn = trimmed.substring(3).trim();
                    if (!cn.isEmpty()) {
                        identities.add(cn);
                    }
                }
            }
        }
        return identities;
    }
}
