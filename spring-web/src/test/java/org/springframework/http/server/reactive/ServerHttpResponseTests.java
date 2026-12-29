/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.server.reactive;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import io.netty.buffer.UnpooledByteBufAllocator;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscription;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.channel.AbortedException;
import reactor.test.StepVerifier;
import reactor.util.context.Context;

import org.springframework.core.ResolvableType;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.core.io.buffer.NettyDataBuffer;
import org.springframework.core.io.buffer.NettyDataBufferFactory;
import org.springframework.core.testfixture.io.buffer.LeakAwareDataBufferFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.codec.EncoderHttpMessageWriter;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.http.codec.json.JacksonJsonEncoder;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link AbstractServerHttpRequest}.
 *
 * @author Rossen Stoyanchev
 * @author Sebastien Deleuze
 * @author Brian Clozel
 */
class ServerHttpResponseTests {

	@Test
	void writeWith() {
		TestServerHttpResponse response = new TestServerHttpResponse();
		response.writeWith(Flux.just(wrap("a"), wrap("b"), wrap("c"))).block();

		assertThat(response.statusCodeWritten).isTrue();
		assertThat(response.headersWritten).isTrue();
		assertThat(response.cookiesWritten).isTrue();

		assertThat(response.body).hasSize(3);
		assertThat(response.body.get(0).toString(StandardCharsets.UTF_8)).isEqualTo("a");
		assertThat(response.body.get(1).toString(StandardCharsets.UTF_8)).isEqualTo("b");
		assertThat(response.body.get(2).toString(StandardCharsets.UTF_8)).isEqualTo("c");
	}

	@Test  // SPR-14952
	void writeAndFlushWithFluxOfDefaultDataBuffer() {
		TestServerHttpResponse response = new TestServerHttpResponse();
		Flux<Flux<DefaultDataBuffer>> flux = Flux.just(Flux.just(wrap("foo")));
		response.writeAndFlushWith(flux).block();

		assertThat(response.statusCodeWritten).isTrue();
		assertThat(response.headersWritten).isTrue();
		assertThat(response.cookiesWritten).isTrue();

		assertThat(response.body).hasSize(1);
		assertThat(response.body.get(0).toString(StandardCharsets.UTF_8)).isEqualTo("foo");
	}

	@Test
	void writeWithFluxError() {
		IllegalStateException error = new IllegalStateException("boo");
		writeWithError(Flux.error(error));
	}

	@Test
	void writeWithMonoError() {
		IllegalStateException error = new IllegalStateException("boo");
		writeWithError(Mono.error(error));
	}

	void writeWithError(Publisher<DataBuffer> body) {
		TestServerHttpResponse response = new TestServerHttpResponse();
		HttpHeaders headers = response.getHeaders();
		headers.setContentType(MediaType.APPLICATION_JSON);
		headers.set(HttpHeaders.CONTENT_ENCODING, "gzip");
		headers.setContentLength(12);
		response.writeWith(body).onErrorComplete().block();

		assertThat(response.statusCodeWritten).isFalse();
		assertThat(response.headersWritten).isFalse();
		assertThat(response.cookiesWritten).isFalse();
		assertThat(headers.headerNames()).doesNotContain(HttpHeaders.CONTENT_TYPE, HttpHeaders.CONTENT_LENGTH,
				HttpHeaders.CONTENT_ENCODING);
		assertThat(response.body).isEmpty();
	}

	@Test
	void setComplete() {
		TestServerHttpResponse response = new TestServerHttpResponse();
		response.setComplete().block();

		assertThat(response.statusCodeWritten).isTrue();
		assertThat(response.headersWritten).isTrue();
		assertThat(response.cookiesWritten).isTrue();
		assertThat(response.body).isEmpty();
	}

	@Test
	void beforeCommitWithComplete() {
		ResponseCookie cookie = ResponseCookie.from("ID", "123").build();
		TestServerHttpResponse response = new TestServerHttpResponse();
		response.beforeCommit(() -> Mono.fromRunnable(() -> response.getCookies().add(cookie.getName(), cookie)));
		response.writeWith(Flux.just(wrap("a"), wrap("b"), wrap("c"))).block();

		assertThat(response.statusCodeWritten).isTrue();
		assertThat(response.headersWritten).isTrue();
		assertThat(response.cookiesWritten).isTrue();
		assertThat(response.getCookies().getFirst("ID")).isSameAs(cookie);

		assertThat(response.body).hasSize(3);
		assertThat(response.body.get(0).toString(StandardCharsets.UTF_8)).isEqualTo("a");
		assertThat(response.body.get(1).toString(StandardCharsets.UTF_8)).isEqualTo("b");
		assertThat(response.body.get(2).toString(StandardCharsets.UTF_8)).isEqualTo("c");
	}

	@Test
	void beforeCommitActionWithSetComplete() {
		ResponseCookie cookie = ResponseCookie.from("ID", "123").build();
		TestServerHttpResponse response = new TestServerHttpResponse();
		response.beforeCommit(() -> {
			response.getCookies().add(cookie.getName(), cookie);
			return Mono.empty();
		});
		response.setComplete().block();

		assertThat(response.statusCodeWritten).isTrue();
		assertThat(response.headersWritten).isTrue();
		assertThat(response.cookiesWritten).isTrue();
		assertThat(response.body).isEmpty();
		assertThat(response.getCookies().getFirst("ID")).isSameAs(cookie);
	}

	@Test // gh-24186, gh-25753
	void beforeCommitErrorShouldLeaveResponseNotCommitted() {

		Consumer<Supplier<Mono<Void>>> tester = preCommitAction -> {
			TestServerHttpResponse response = new TestServerHttpResponse();
			response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
			response.getHeaders().setContentLength(3);
			response.beforeCommit(preCommitAction);

			StepVerifier.create(response.writeWith(Flux.just(wrap("body"))))
					.expectErrorMessage("Max sessions")
					.verify();

			assertThat(response.statusCodeWritten).isFalse();
			assertThat(response.headersWritten).isFalse();
			assertThat(response.cookiesWritten).isFalse();
			assertThat(response.isCommitted()).isFalse();
			assertThat(response.getHeaders().isEmpty()).isTrue();

			// Handle the error
			response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
			StepVerifier.create(response.setComplete()).verifyComplete();

			assertThat(response.statusCodeWritten).isTrue();
			assertThat(response.headersWritten).isTrue();
			assertThat(response.cookiesWritten).isTrue();
			assertThat(response.isCommitted()).isTrue();
		};

		tester.accept(() -> Mono.error(new IllegalStateException("Max sessions")));
		tester.accept(() -> {
			throw new IllegalStateException("Max sessions");
		});
	}

	@Test
	void isCommittedShouldReturnFalseDuringBeforeCommit() {
		TestServerHttpResponse response = new TestServerHttpResponse();
		AtomicBoolean committed = new AtomicBoolean(true);

		response.beforeCommit(() -> {
			committed.set(response.isCommitted());
			return Mono.empty();
		});
		response.setComplete().block();

		assertThat(committed).isFalse();
		assertThat(response.isCommitted()).isTrue();
	}

	@Test // gh-26232
	void monoResponseShouldNotLeakIfCancelled() {
		LeakAwareDataBufferFactory bufferFactory = new LeakAwareDataBufferFactory();
		MockServerHttpRequest request = MockServerHttpRequest.get("/").build();
		MockServerHttpResponse response = new MockServerHttpResponse(bufferFactory);
		response.setWriteHandler(flux -> {
			throw AbortedException.beforeSend();
		});

		HttpMessageWriter<Object> messageWriter = new EncoderHttpMessageWriter<>(new JacksonJsonEncoder());
		Mono<Void> result = messageWriter.write(Mono.just(Collections.singletonMap("foo", "bar")),
				ResolvableType.forClass(Mono.class), ResolvableType.forClass(Map.class), null,
				request, response, Collections.emptyMap());

		StepVerifier.create(result).expectError(AbortedException.class).verify();

		bufferFactory.checkForLeaks();
	}

	@Test // gh-36438
	void monoResponseShouldReleaseOnceIfCancelledBeforeWrite() {
		NettyDataBuffer buffer = retainedNettyBuffer();
		MockServerHttpResponse response = new MockServerHttpResponse();
		AtomicBoolean bodySubscribed = new AtomicBoolean();
		// subscribe to the body, but get cancelled before requesting it
		response.setWriteHandler(body -> Mono.create(sink -> body.subscribe(new BaseSubscriber<>() {
			@Override
			protected void hookOnSubscribe(Subscription subscription) {
				bodySubscribed.set(true);
				sink.onCancel(this);
			}
			@Override
			public Context currentContext() {
				// propagate the Context, like Reactor Netty does
				return Context.of(sink.contextView());
			}
		})));

		response.writeWith(Mono.just(buffer)).subscribe().dispose();

		assertThat(bodySubscribed).isTrue();
		assertThat(buffer.getNativeBuffer().refCnt()).isEqualTo(1);
		buffer.release();
	}

	@Test // gh-37515
	void monoResponseShouldNotReleaseAfterWriteFailure() {
		NettyDataBuffer buffer = retainedNettyBuffer();
		MockServerHttpResponse response = new MockServerHttpResponse();
		// take ownership of the buffer and fail to write it, like Reactor Netty would
		response.setWriteHandler(body -> body.map(NettyDataBufferFactory::toByteBuf).flatMap(byteBuf -> {
			byteBuf.release();
			return Mono.error(new IllegalStateException("write failed"));
		}).then());

		StepVerifier.create(response.writeWith(Mono.just(buffer)))
				.expectError(IllegalStateException.class)
				.verify();

		assertThat(buffer.getNativeBuffer().refCnt()).isEqualTo(1);
		buffer.release();
	}


	/**
	 * Return a buffer with an extra reference held by the test: a reference
	 * count of 1 after the write means the response released it exactly once.
	 */
	private static NettyDataBuffer retainedNettyBuffer() {
		NettyDataBuffer buffer = new NettyDataBufferFactory(UnpooledByteBufAllocator.DEFAULT).allocateBuffer(8);
		buffer.write(new byte[8]);
		buffer.retain();
		return buffer;
	}

	private DefaultDataBuffer wrap(String a) {
		return DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(a.getBytes(StandardCharsets.UTF_8)));
	}


	private static class TestServerHttpResponse extends AbstractServerHttpResponse {

		private boolean statusCodeWritten;

		private boolean headersWritten;

		private boolean cookiesWritten;

		private final List<DataBuffer> body = new ArrayList<>();

		public TestServerHttpResponse() {
			super(DefaultDataBufferFactory.sharedInstance);
		}

		@Override
		public <T> T getNativeResponse() {
			throw new IllegalStateException("This is a mock. No running server, no native response.");
		}

		@Override
		public void applyStatusCode() {
			assertThat(this.statusCodeWritten).isFalse();
			this.statusCodeWritten = true;
		}

		@Override
		protected void applyHeaders() {
			assertThat(this.headersWritten).isFalse();
			this.headersWritten = true;
		}

		@Override
		protected void applyCookies() {
			assertThat(this.cookiesWritten).isFalse();
			this.cookiesWritten = true;
		}

		@Override
		protected Mono<Void> writeWithInternal(Publisher<? extends DataBuffer> body) {
			return Flux.from(body).map(b -> {
				this.body.add(b);
				return b;
			}).then();
		}

		@Override
		protected Mono<Void> writeAndFlushWithInternal(
				Publisher<? extends Publisher<? extends DataBuffer>> bodyWithFlush) {
			return Flux.from(bodyWithFlush).flatMap(body ->
				Flux.from(body).map(b -> {
					this.body.add(b);
					return b;
				})
			).then();
		}
	}

}
