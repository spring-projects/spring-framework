/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.socket.sockjs.transport.session;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.sockjs.frame.DefaultSockJsFrameFormat;
import org.springframework.web.socket.sockjs.frame.SockJsFrame;
import org.springframework.web.socket.sockjs.frame.SockJsFrameFormat;
import org.springframework.web.socket.sockjs.transport.SockJsServiceConfig;
import org.springframework.web.socket.sockjs.transport.session.HttpSockJsSessionTests.TestAbstractHttpSockJsSession;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;
import org.springframework.web.testfixture.servlet.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Tests for {@link AbstractHttpSockJsSession}.
 *
 * @author Rossen Stoyanchev
 */
class HttpSockJsSessionTests extends AbstractSockJsSessionTests<TestAbstractHttpSockJsSession> {

	protected MockHttpServletRequest servletRequest = new MockHttpServletRequest();

	protected MockHttpServletResponse servletResponse = new MockHttpServletResponse();

	protected ServerHttpRequest request = new ServletServerHttpRequest(this.servletRequest);

	protected ServerHttpResponse response = new ServletServerHttpResponse(this.servletResponse);

	private SockJsFrameFormat frameFormat = new DefaultSockJsFrameFormat("%s");


	@Override
	protected TestAbstractHttpSockJsSession initSockJsSession() {
		return new TestAbstractHttpSockJsSession(this.sockJsConfig, this.webSocketHandler, null);
	}

	@BeforeEach
	@Override
	protected void setUp() {
		super.setUp();
		this.servletRequest.setAsyncSupported(true);
	}

	@Test
	void handleInitialRequest() throws Exception {
		this.session.handleInitialRequest(this.request, this.response, this.frameFormat);

		assertThat(this.servletResponse.getContentAsString()).isEqualTo("hhh\no");
		assertThat(this.servletRequest.isAsyncStarted()).isTrue();

		verify(this.webSocketHandler).afterConnectionEstablished(this.session);
	}

	@Test // gh-37969
	void handshakeHeadersAreCopied() {
		this.servletRequest.addHeader("abc", "1");
		this.session.handleInitialRequest(this.request, this.response, this.frameFormat);
		this.servletRequest.removeHeader("abc");
		this.servletRequest.addHeader("abc", "2");

		assertThat(this.session.getHandshakeHeaders().getFirst("abc")).isEqualTo("1");
	}

	@Test
	void handleSuccessiveRequest() throws Exception {
		this.session.getMessageCache().add("x");
		this.session.handleSuccessiveRequest(this.request, this.response, this.frameFormat);

		assertThat(this.servletRequest.isAsyncStarted()).isTrue();
		assertThat(this.session.wasHeartbeatScheduled()).isTrue();
		assertThat(this.session.wasCacheFlushed()).isTrue();
		assertThat(this.servletResponse.getContentAsString()).isEqualTo("hhh\n");

		verifyNoMoreInteractions(this.webSocketHandler);
	}

	@Test
	void closeWritesCloseFrameUnderResponseLock() throws Exception {
		LockCheckingResponse lockCheckingResponse = new LockCheckingResponse(this.servletResponse, this.session.responseLock);
		this.session.handleInitialRequest(this.request, lockCheckingResponse, this.frameFormat);
		this.session.close(CloseStatus.PROTOCOL_ERROR);

		assertThat(this.servletResponse.getContentAsString()).isEqualTo("hhh\noc[1002,\"\"]");
		assertThat(lockCheckingResponse.writtenWithoutLock).isFalse();
	}


	private static class LockCheckingResponse extends ServletServerHttpResponse {

		private final Object lock;

		private boolean writtenWithoutLock;

		LockCheckingResponse(HttpServletResponse servletResponse, Object lock) {
			super(servletResponse);
			this.lock = lock;
		}

		@Override
		public OutputStream getBody() throws IOException {
			return new FilterOutputStream(super.getBody()) {
				@Override
				public void write(byte[] b, int off, int len) throws IOException {
					if (!Thread.holdsLock(LockCheckingResponse.this.lock)) {
						LockCheckingResponse.this.writtenWithoutLock = true;
					}
					this.out.write(b, off, len);
				}
			};
		}
	}


	static class TestAbstractHttpSockJsSession extends StreamingSockJsSession {

		private IOException exceptionOnWriteFrame;

		private boolean cacheFlushed;

		private boolean heartbeatScheduled;


		TestAbstractHttpSockJsSession(SockJsServiceConfig config, WebSocketHandler handler,
				Map<String, Object> attributes) {

			super("1", config, handler, attributes);
		}

		@Override
		protected byte[] getPrelude(ServerHttpRequest request) {
			return "hhh\n".getBytes();
		}

		boolean wasCacheFlushed() {
			return this.cacheFlushed;
		}

		boolean wasHeartbeatScheduled() {
			return this.heartbeatScheduled;
		}

		void setExceptionOnWriteFrame(IOException exceptionOnWriteFrame) {
			this.exceptionOnWriteFrame = exceptionOnWriteFrame;
		}

		@Override
		protected void flushCache() {
			this.cacheFlushed = true;
			scheduleHeartbeat();
		}

		@Override
		protected void scheduleHeartbeat() {
			this.heartbeatScheduled = true;
		}

		@Override
		protected synchronized void writeFrameInternal(SockJsFrame frame) throws IOException {
			if (this.exceptionOnWriteFrame != null) {
				throw this.exceptionOnWriteFrame;
			}
			else {
				super.writeFrameInternal(frame);
			}
		}
	}

}
