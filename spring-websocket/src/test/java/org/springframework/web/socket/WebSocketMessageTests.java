/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.socket;

import java.nio.ByteBuffer;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.TestInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for messages send from server-side.
 *
 * @author Alex Panchenko
 */
@NullMarked
class WebSocketMessageTests extends AbstractWebSocketIntegrationTests {
	private static final String WS_PATH = "/ws";

	@Override
	protected Class<?>[] getAnnotatedConfigClasses() {
		return new Class<?>[]{ TestConfig.class };
	}

	@ParameterizedWebSocketTest
	void text(WebSocketTestServer server, WebSocketClient webSocketClient, TestInfo testInfo) throws Exception {
		super.setup(server, webSocketClient, testInfo);

		var messages = connectSendAndReceive("text", 1);
		assertThat(messages.element().getPayload()).isEqualTo("Hello, world!");
	}

	@ParameterizedWebSocketTest
	void textPartial(WebSocketTestServer server, WebSocketClient webSocketClient, TestInfo testInfo) throws Exception {
		super.setup(server, webSocketClient, testInfo);

		var messages = connectSendAndReceive("textPartial", 1);
		assertThat(messages.element().getPayload()).isEqualTo("Hello, world!");
	}

	@ParameterizedWebSocketTest
	void binary(WebSocketTestServer server, WebSocketClient webSocketClient, TestInfo testInfo) throws Exception {
		super.setup(server, webSocketClient, testInfo);

		var messages = connectSendAndReceive("binary", 1);
		assertThat(messages.element().getPayload()).isEqualTo(ByteBuffer.wrap(new byte[]{ 1, 2 }));
	}

	@ParameterizedWebSocketTest
	void binaryPartial(WebSocketTestServer server, WebSocketClient webSocketClient, TestInfo testInfo)
			throws Exception {
		super.setup(server, webSocketClient, testInfo);

		var messages = connectSendAndReceive("binaryPartial", 1);
		assertThat(messages.element().getPayload()).isEqualTo(ByteBuffer.wrap(new byte[]{ 1, 2 }));
	}

	private BlockingQueue<WebSocketMessage<?>> connectSendAndReceive(String command, int expectedMessageCount)
			throws Exception {
		final BlockingQueue<WebSocketMessage<?>> messages = new LinkedBlockingQueue<>();
		final CountDownLatch waitingFor = new CountDownLatch(expectedMessageCount);
		WebSocketHandler handler = new AbstractWebSocketHandler() {
			@Override
			public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) {
				messages.add(message);
				waitingFor.countDown();
			}
		};
		try (WebSocketSession session = this.webSocketClient.execute(handler, getWsBaseUrl() + WS_PATH).get()) {
			session.sendMessage(new TextMessage(command));
			assertThat(waitingFor.await(5, TimeUnit.SECONDS)).isTrue();
		}
		assertThat(messages).hasSize(expectedMessageCount);
		return messages;
	}

	@Configuration
	@EnableWebSocket
	static class TestConfig implements WebSocketConfigurer {
		@Autowired
		private DefaultHandshakeHandler handshakeHandler;  // can't rely on classpath for server detection

		@Override
		public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
			registry.addHandler(handler(), WS_PATH).setHandshakeHandler(handshakeHandler);
		}

		@Bean
		TestWebSocketHandler handler() {
			return new TestWebSocketHandler();
		}
	}

	private static class TestWebSocketHandler extends AbstractWebSocketHandler {
		@Override
		protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
			switch (message.getPayload()) {
				case "text" -> {
					session.sendMessage(new TextMessage("Hello, world!"));
				}
				case "textPartial" -> {
					session.sendMessage(new TextMessage("Hello, ", false));
					session.sendMessage(new TextMessage("world!", true));
				}
				case "binary" -> {
					session.sendMessage(new BinaryMessage(new byte[]{ 1, 2 }));
				}
				case "binaryPartial" -> {
					session.sendMessage(new BinaryMessage(new byte[]{ 1 }, false));
					session.sendMessage(new BinaryMessage(new byte[]{ 2 }, true));
				}
			}
		}
	}
}
