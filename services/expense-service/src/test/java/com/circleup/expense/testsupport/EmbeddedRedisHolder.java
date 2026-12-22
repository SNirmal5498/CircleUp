package com.circleup.expense.testsupport;

import redis.embedded.RedisServer;

import java.io.IOException;
import java.net.ServerSocket;

/**
 * Shared singleton embedded Redis server for self-contained Spring Boot integration tests.
 */
public final class EmbeddedRedisHolder {

	private static volatile RedisServer redisServer;
	private static volatile int port = -1;

	private EmbeddedRedisHolder() {
	}

	public static synchronized int ensureStarted() {
		if (redisServer != null && redisServer.isActive()) {
			return port;
		}
		int freePort = findAvailablePort();
		try {
			RedisServer server = new RedisServer(freePort);
			server.start();
			redisServer = server;
			port = freePort;
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				try {
					server.stop();
				} catch (Exception ignored) {
				}
			}));
			return port;
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to start embedded Redis server for tests", ex);
		}
	}

	private static int findAvailablePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			socket.setReuseAddress(true);
			return socket.getLocalPort();
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to allocate ephemeral port for embedded Redis", ex);
		}
	}
}
