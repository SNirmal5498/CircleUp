package com.circleup.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for optional best-effort profile initialization in User Service after registration.
 */
@ConfigurationProperties(prefix = "circleup.user-service")
public class UserProfileSyncProperties {

	private boolean syncEnabled = false;
	private String transport = "rest";
	private String baseUrl = "http://localhost:8081";
	private int timeoutMs = 3000;
	private String grpcTarget = "circleup-user:9091";
	private boolean grpcTlsEnabled = true;
	private String grpcCertChainPath = "";
	private String grpcPrivateKeyPath = "";
	private String grpcTrustCertPath = "";
	private String grpcServerAuthorityOverride = "";

	public boolean isSyncEnabled() {
		return syncEnabled;
	}

	public void setSyncEnabled(boolean syncEnabled) {
		this.syncEnabled = syncEnabled;
	}

	public String getTransport() {
		return transport;
	}

	public void setTransport(String transport) {
		this.transport = transport;
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public int getTimeoutMs() {
		return timeoutMs;
	}

	public void setTimeoutMs(int timeoutMs) {
		this.timeoutMs = timeoutMs;
	}

	public String getGrpcTarget() {
		return grpcTarget;
	}

	public void setGrpcTarget(String grpcTarget) {
		this.grpcTarget = grpcTarget;
	}

	public boolean isGrpcTlsEnabled() {
		return grpcTlsEnabled;
	}

	public void setGrpcTlsEnabled(boolean grpcTlsEnabled) {
		this.grpcTlsEnabled = grpcTlsEnabled;
	}

	public String getGrpcCertChainPath() {
		return grpcCertChainPath;
	}

	public void setGrpcCertChainPath(String grpcCertChainPath) {
		this.grpcCertChainPath = grpcCertChainPath;
	}

	public String getGrpcPrivateKeyPath() {
		return grpcPrivateKeyPath;
	}

	public void setGrpcPrivateKeyPath(String grpcPrivateKeyPath) {
		this.grpcPrivateKeyPath = grpcPrivateKeyPath;
	}

	public String getGrpcTrustCertPath() {
		return grpcTrustCertPath;
	}

	public void setGrpcTrustCertPath(String grpcTrustCertPath) {
		this.grpcTrustCertPath = grpcTrustCertPath;
	}

	public String getGrpcServerAuthorityOverride() {
		return grpcServerAuthorityOverride;
	}

	public void setGrpcServerAuthorityOverride(String grpcServerAuthorityOverride) {
		this.grpcServerAuthorityOverride = grpcServerAuthorityOverride;
	}
}
