/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.codec.multipart;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.reactivestreams.Subscription;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.PooledDataBuffer;
import org.springframework.core.testfixture.io.buffer.AbstractLeakCheckingTests;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link MultipartParser}.
 *
 * @author Hyunsik Kang
 */
class MultipartParserTests extends AbstractLeakCheckingTests {

	@Test  // gh-37115
	void cancelWithQueuedBodyTokensReleasesBuffers() {
		byte[] boundary = "simple-boundary".getBytes(UTF_8);
		String content = "--simple-boundary\r\nContent-Type: text/plain\r\n\r\n" +
				"a".repeat(1024) + "\r\n--simple-boundary--\r\n";
		byte[] bytes = content.getBytes(UTF_8);
		DataBuffer buffer = this.bufferFactory.allocateBuffer(bytes.length);
		buffer.write(bytes);

		Flux<MultipartParser.Token> tokens = MultipartParser.parse(Flux.just(buffer), boundary, 8192, UTF_8);

		List<MultipartParser.Token> received = new ArrayList<>();
		BaseSubscriber<MultipartParser.Token> subscriber = new BaseSubscriber<>() {
			@Override
			protected void hookOnSubscribe(Subscription subscription) {
				request(1);
			}
			@Override
			protected void hookOnNext(MultipartParser.Token token) {
				received.add(token);
			}
		};
		tokens.subscribe(subscriber);
		// Flux.just delivers synchronously, so by now the parser has emitted the headers
		// token and all body tokens; the body tokens beyond the requested demand of 1 are
		// held in the Flux.create sink queue. Cancelling discards that queue, and the
		// buffers inside the discarded body tokens must be released.
		subscriber.cancel();

		assertThat(received).singleElement().isInstanceOf(MultipartParser.HeadersToken.class);
	}

	@Test  // gh-37115
	void cancelWhileEmittingBodyTokensKeepsEmittedBuffersAllocated() {
		byte[] boundary = "simple-boundary".getBytes(UTF_8);
		String content = "--simple-boundary\r\nContent-Type: text/plain\r\n\r\n" +
				"a".repeat(1024) + "\r\n" +
				"--simple-boundary\r\nContent-Type: text/plain\r\n\r\n" +
				"b".repeat(1024) + "\r\n--simple-boundary--\r\n";
		byte[] bytes = content.getBytes(UTF_8);
		DataBuffer buffer = this.bufferFactory.allocateBuffer(bytes.length);
		buffer.write(bytes);

		Flux<MultipartParser.Token> tokens = MultipartParser.parse(Flux.just(buffer), boundary, 8192, UTF_8);

		List<DataBuffer> receivedBuffers = new ArrayList<>();
		BaseSubscriber<MultipartParser.Token> subscriber = new BaseSubscriber<>() {
			@Override
			protected void hookOnSubscribe(Subscription subscription) {
				request(Long.MAX_VALUE);
			}
			@Override
			protected void hookOnNext(MultipartParser.Token token) {
				if (token instanceof MultipartParser.BodyToken bodyToken) {
					receivedBuffers.add(bodyToken.buffer());
					cancel();
				}
			}
		};
		tokens.subscribe(subscriber);

		// The cancellation above arrives while the parser emits its queued body buffers.
		// Ownership of an emitted buffer belongs to the sink, so the parser must not
		// release it on disposal: with Netty, body buffers are slices of the inbound
		// buffer, and releasing one twice releases the inbound buffer prematurely.
		assertThat(receivedBuffers).isNotEmpty();
		assertThat(receivedBuffers).allSatisfy(received ->
				assertThat(((PooledDataBuffer) received).isAllocated()).isTrue());
		receivedBuffers.forEach(DataBufferUtils::release);
	}

	static Stream<Arguments> splitInsideDelimiterSuffix() {
		return Stream.of(
				Arguments.of("--simple-boundary\r\nContent-Type: text/plain\r\n\r\nfoo\r\n" +
						"--simple-boundary\r\nContent-Type: text/plain\r\n\r\nbar\r\n--simple-boundary--",
						List.of("foo", "bar")),
				Arguments.of("--simple-boundary\r\nContent-Type: text/plain\r\n\r\n\r\n--simple-boundary--",
						List.of("")),
				Arguments.of("preamble\r\n--simple-boundary\r\nContent-Type: text/plain\r\n\r\nfoo\r\n" +
						"--simple-boundary--", List.of("foo")));
	}

	@ParameterizedTest
	@MethodSource
	void splitInsideDelimiterSuffix(String content, List<String> expectedBodies) {
		byte[] boundary = "simple-boundary".getBytes(UTF_8);
		byte[] bytes = content.getBytes(UTF_8);

		// A buffer boundary may fall anywhere, including between the two bytes
		// (CRLF or "--") that follow a delimiter
		for (int split = 1; split < bytes.length; split++) {
			DataBuffer first = this.bufferFactory.allocateBuffer(split);
			first.write(bytes, 0, split);
			DataBuffer second = this.bufferFactory.allocateBuffer(bytes.length - split);
			second.write(bytes, split, bytes.length - split);

			List<MultipartParser.Token> tokens = MultipartParser.parse(Flux.just(first, second), boundary, 8192, UTF_8)
					.collectList().block();

			List<String> bodies = new ArrayList<>();
			for (MultipartParser.Token token : tokens) {
				if (token instanceof MultipartParser.HeadersToken) {
					bodies.add("");
				}
				else if (token instanceof MultipartParser.BodyToken bodyToken) {
					DataBuffer buffer = bodyToken.buffer();
					int last = bodies.size() - 1;
					bodies.set(last, bodies.get(last) + buffer.toString(UTF_8));
					DataBufferUtils.release(buffer);
				}
			}
			assertThat(bodies).as("Split at %d", split).isEqualTo(expectedBodies);
		}
	}

}
