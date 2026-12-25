package com.circleup.media.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties for Media Service's internal gRPC client to Group Service.
 */
@ConfigurationProperties(prefix = "circleup.group-service.grpc")
public class GrpcClientProperties {

	private String target = "circleup-group:9093";
	private boolean tlsEnabled = true;
	private String certChainPath = "";
	private String privateKeyPath = "";
	private String trustCertPath = "";
	private String serverAuthorityOverride = "";
	private Duration deadline = Duration.ofSeconds(3);

	public String getTarget() {
		return target;
	}

	public void setTarget(String target) {
		this.target = target;
	}

	public boolean isTlsEnabled() {
		return tlsEnabled;
	}

	public void setTlsEnabled(boolean tlsEnabled) {
		this.tlsEnabled = tlsEnabled;
	}

	public String getCertChainPath() {
		return certChainPath;
	}

	public void setCertChainPath(String certChainPath) {
		this.certChainPath = certChainPath;
	}

	public String getPrivateKeyPath() {
		return privateKeyPath;
	}

	public void setPrivateKeyPath(String privateKeyPath) {
		this.privateKeyPath = privateKeyPath;
	}

	public String getTrustCertPath() {
		return trustCertPath;
	}

	public void setTrustCertPath(String trustCertPath) {
		this.trustCertPath = trustCertPath;
	}

	public String getServerAuthorityOverride() {
		return serverAuthorityOverride;
	}

	public void setServerAuthorityOverride(String serverAuthorityOverride) {
		this.serverAuthorityOverride = serverAuthorityOverride;
	}

	public Duration getDeadline() {
		return deadline;
	}

	public void setDeadline(Duration deadline) {
		this.deadline = deadline;
	}
}
