/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.messaging.tcp.reactor;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.netty.resources.ConnectionProvider;
import reactor.netty.resources.LoopResources;
import reactor.netty.tcp.TcpClient;

import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompReactorNettyCodec;
import org.springframework.messaging.tcp.TcpConnection;
import org.springframework.messaging.tcp.TcpConnectionHandler;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ReactorNettyTcpClient}.
 *
 * @author Rossen Stoyanchev
 */
class ReactorNettyTcpClientTests {

	private ServerSocket serverSocket;

	private final List<Socket> sockets = new CopyOnWriteArrayList<>();

	private final LoopResources loopResources = LoopResources.create("test-loop");

	private ReactorNettyTcpClient<byte[]> client;


	@BeforeEach
	void setup() throws Exception {
		this.serverSocket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread thread = new Thread(() -> runServerHandler(this.serverSocket, this.sockets));
		thread.setDaemon(true);
		thread.start();

		TcpClient tcpClient = TcpClient.create(ConnectionProvider.newConnection())
				.host("127.0.0.1")
				.port(this.serverSocket.getLocalPort())
				.runOn(this.loopResources);

		this.client = new ReactorNettyTcpClient<>(tcpClient, new StompReactorNettyCodec());
	}

	@AfterEach
	void tearDown() throws Exception {
		this.client.shutdownAsync().get(5, TimeUnit.SECONDS);
		this.serverSocket.close();
		for (Socket socket : this.sockets) {
			socket.close();
		}
		this.loopResources.disposeLater(Duration.ZERO, Duration.ofSeconds(5))
				.block(Duration.ofSeconds(10));
	}

	private static void runServerHandler(ServerSocket serverSocket, List<Socket> sockets) {
		try {
			// First connection: send messages and close
			Socket socket = serverSocket.accept();
			sockets.add(socket);
			OutputStream out = socket.getOutputStream();
			for (int i = 0; i < 10; i++) {
				out.write("MESSAGE\ndestination:/a\n\nhello\0".getBytes(StandardCharsets.UTF_8));
			}
			out.flush();
			socket.close();

			// Subsequent connection: keep open
			while (!serverSocket.isClosed()) {
				sockets.add(serverSocket.accept());
			}
		}
		catch (Exception ex) {
			// server shut down
		}
	}



	@Test // gh-37803
	void afterConnectionClosedBeforeReconnect() throws Exception {
		TestTcpConnectionHandler handler = new TestTcpConnectionHandler();
		this.client.connectAsync(handler, attempt -> 10L);
		handler.await();

		List<String> events = handler.events;
		assertThat(events.indexOf("closed-1")).as("events: " + events).isLessThan(events.indexOf("connected-2"));
	}


	private static class TestTcpConnectionHandler implements TcpConnectionHandler<byte[]> {

		private final CountDownLatch firstCloseLatch = new CountDownLatch(1);

		private final CountDownLatch secondConnectLatch = new CountDownLatch(1);

		private final AtomicInteger connectCount = new AtomicInteger();

		private final List<String> events = new CopyOnWriteArrayList<>();

		private final AtomicInteger closeCount = new AtomicInteger();

		public void await() throws InterruptedException {
			assertThat(this.firstCloseLatch.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(this.secondConnectLatch.await(10, TimeUnit.SECONDS)).isTrue();
		}

		@Override
		public void afterConnected(TcpConnection<byte[]> connection) {
			int count = this.connectCount.incrementAndGet();
			this.events.add("connected-" + count);
			if (count == 2) {
				this.secondConnectLatch.countDown();
			}
		}

		@Override
		public void afterConnectFailure(Throwable ex) {
			this.events.add("connectFailure");
		}

		@Override
		public void handleMessage(Message<byte[]> message) {
			// Slow handling of the 1st message of the 1st connection:
			// keeps the close signal queued while the client might reconnect
			if (this.events.size() == 1) {
				this.events.add("message-" + this.connectCount.get());
				try {
					this.secondConnectLatch.await(1, TimeUnit.SECONDS);
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
			}
		}

		@Override
		public void handleFailure(Throwable ex) {
			this.events.add("failure-" + this.closeCount.incrementAndGet());
		}

		@Override
		public void afterConnectionClosed() {
			this.events.add("closed-" + this.closeCount.incrementAndGet());
			this.firstCloseLatch.countDown();
		}
	}

}
