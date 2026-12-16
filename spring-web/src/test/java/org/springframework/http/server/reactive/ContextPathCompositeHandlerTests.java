/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.server.reactive;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpStatus;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link ContextPathCompositeHandler}.
 *
 * @author Rossen Stoyanchev
 */
class ContextPathCompositeHandlerTests {

	@Test
	void invalidContextPath() {
		testInvalid("  ", "Context path must not be empty");
		testInvalid("path", "Context path must begin with '/'");
		testInvalid("/path/", "Context path must not end with '/'");
	}

	private void testInvalid(String contextPath, String expectedError) {
		assertThatIllegalArgumentException().isThrownBy(() ->
				new ContextPathCompositeHandler(Collections.singletonMap(contextPath, new TestHttpHandler())))
			.withMessage(expectedError);
	}

	@Test
	void match() {
		TestHttpHandler handler1 = new TestHttpHandler();
		TestHttpHandler handler2 = new TestHttpHandler();
		TestHttpHandler handler3 = new TestHttpHandler();

		Map<String, HttpHandler> map = new HashMap<>();
		map.put("/path", handler1);
		map.put("/another/path", handler2);
		map.put("/yet/another/path", handler3);

		testHandle("/another/path/and/more", map);

		assertInvoked(handler2, "/another/path");
		assertNotInvoked(handler1, handler3);
	}

	@Test
	void matchWithContextPathEqualToPath() {
		TestHttpHandler handler1 = new TestHttpHandler();
		TestHttpHandler handler2 = new TestHttpHandler();
		TestHttpHandler handler3 = new TestHttpHandler();

		Map<String, HttpHandler> map = new HashMap<>();
		map.put("/path", handler1);
		map.put("/another/path", handler2);
		map.put("/yet/another/path", handler3);

		testHandle("/path", map);

		assertInvoked(handler1, "/path");
		assertNotInvoked(handler2, handler3);
	}

	@Test
	void matchWithTrailingSlash() {
		TestHttpHandler handler = new TestHttpHandler();
		Map<String, HttpHandler> map = Collections.singletonMap("/path", handler);

		testHandle("/path/", map);

		assertInvoked(handler, "/path");
	}

	@Test
	void matchSkipsPartialSegmentMatch() {
		TestHttpHandler handler1 = new TestHttpHandler();
		TestHttpHandler handler2 = new TestHttpHandler();

		Map<String, HttpHandler> map = new LinkedHashMap<>();
		map.put("/api", handler1);
		map.put("/apiX", handler2);

		testHandle("/apiX/foo", map);

		assertInvoked(handler2, "/apiX");
		assertNotInvoked(handler1);
	}

	@Test
	void matchWithRootContextPath() {
		TestHttpHandler handler = new TestHttpHandler();
		Map<String, HttpHandler> map = Collections.singletonMap("/", handler);

		testHandle("/any/path", map);

		assertInvoked(handler, "");
	}

	@Test
	void matchWithNativeContextPath() {
		MockServerHttpRequest request = MockServerHttpRequest
				.get("/yet/another/path")
				.contextPath("/yet")  // contextPath in underlying request
				.build();

		TestHttpHandler handler = new TestHttpHandler();
		Map<String, HttpHandler> map = Collections.singletonMap("/another/path", handler);

		new ContextPathCompositeHandler(map).handle(request, new MockServerHttpResponse());

		assertThat(handler.wasInvoked()).isTrue();
		assertThat(handler.getRequest().getPath().contextPath().value()).isEqualTo("/yet/another/path");
	}

	@Test
	void notFound() {
		TestHttpHandler handler1 = new TestHttpHandler();
		TestHttpHandler handler2 = new TestHttpHandler();

		Map<String, HttpHandler> map = new HashMap<>();
		map.put("/path", handler1);
		map.put("/another/path", handler2);

		ServerHttpResponse response = testHandle("/yet/another/path", map);

		assertNotInvoked(handler1, handler2);
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}

	@Test
	void notFoundWithPartialSegmentMatch() {
		TestHttpHandler handler = new TestHttpHandler();
		Map<String, HttpHandler> map = Collections.singletonMap("/path", handler);

		for (String path : new String[] {"/path1/more", "/path.1", "/pathX"}) {
			ServerHttpResponse response = testHandle(path, map);
			assertNotInvoked(handler);
			assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		}
	}

	@Test // SPR-17144
	void notFoundWithCommitAction() {

		AtomicBoolean commitInvoked = new AtomicBoolean();

		ServerHttpRequest request = MockServerHttpRequest.get("/unknown/path").build();
		ServerHttpResponse response = new MockServerHttpResponse();
		response.beforeCommit(() -> {
			commitInvoked.set(true);
			return Mono.empty();
		});

		Map<String, HttpHandler> map = new HashMap<>();
		TestHttpHandler handler = new TestHttpHandler();
		map.put("/path", handler);
		new ContextPathCompositeHandler(map).handle(request, response).block(Duration.ofSeconds(5));

		assertNotInvoked(handler);
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		assertThat(commitInvoked.get()).isTrue();
	}


	private ServerHttpResponse testHandle(String pathToHandle, Map<String, HttpHandler> handlerMap) {
		ServerHttpRequest request = MockServerHttpRequest.get(pathToHandle).build();
		ServerHttpResponse response = new MockServerHttpResponse();
		new ContextPathCompositeHandler(handlerMap).handle(request, response).block(Duration.ofSeconds(5));
		return response;
	}

	private void assertInvoked(TestHttpHandler handler, String contextPath) {
		assertThat(handler.wasInvoked()).isTrue();
		assertThat(handler.getRequest().getPath().contextPath().value()).isEqualTo(contextPath);
	}

	private void assertNotInvoked(TestHttpHandler... handlers) {
		Arrays.stream(handlers).forEach(handler -> assertThat(handler.wasInvoked()).isFalse());
	}


	@SuppressWarnings("WeakerAccess")
	private static class TestHttpHandler implements HttpHandler {

		private ServerHttpRequest request;

		public boolean wasInvoked() {
			return (this.request != null);
		}

		public ServerHttpRequest getRequest() {
			return this.request;
		}

		@Override
		public Mono<Void> handle(ServerHttpRequest request, ServerHttpResponse response) {
			this.request = request;
			return Mono.empty();
		}
	}

}
