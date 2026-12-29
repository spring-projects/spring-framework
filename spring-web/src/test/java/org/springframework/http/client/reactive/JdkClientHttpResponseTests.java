/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http.client.reactive;

import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link JdkClientHttpResponse}.
 *
 * @since 7.1.2
 */
class JdkClientHttpResponseTests {

	@Test  // gh-37958
	void cancelPropagatesToUpstream() {
		AtomicBoolean cancelled = new AtomicBoolean();
		Flow.Publisher<List<ByteBuffer>> publisher = subscriber ->
				subscriber.onSubscribe(new Flow.Subscription() {
					private boolean sent;

					@Override
					public void request(long count) {
						if (!this.sent && count > 0) {
							this.sent = true;
							subscriber.onNext(List.of(ByteBuffer.wrap("data".getBytes(StandardCharsets.UTF_8))));
						}
					}

					@Override
					public void cancel() {
						cancelled.set(true);
					}
				});

		JdkClientHttpResponse response = createResponse(publisher);

		StepVerifier.create(response.getBody(), 1)
				.consumeNextWith(DataBufferUtils::release)
				.thenCancel()
				.verify();

		assertThat(cancelled).isTrue();
	}

	@Test  // gh-37958
	void cancelBeforeDataPropagatesToUpstream() {
		AtomicBoolean cancelled = new AtomicBoolean();
		Flow.Publisher<List<ByteBuffer>> publisher = subscriber ->
				subscriber.onSubscribe(new Flow.Subscription() {
					@Override
					public void request(long count) {
					}

					@Override
					public void cancel() {
						cancelled.set(true);
					}
				});

		JdkClientHttpResponse response = createResponse(publisher);

		StepVerifier.create(response.getBody(), 0)
				.thenCancel()
				.verify();

		assertThat(cancelled).isTrue();
	}

	@Test  // gh-37958
	void multipleBodySubscriptionsAreRejected() {
		Flow.Publisher<List<ByteBuffer>> publisher = subscriber ->
				subscriber.onSubscribe(new Flow.Subscription() {
					@Override
					public void request(long count) {
						subscriber.onComplete();
					}

					@Override
					public void cancel() {
					}
				});

		JdkClientHttpResponse response = createResponse(publisher);

		StepVerifier.create(response.getBody()).verifyComplete();
		StepVerifier.create(response.getBody())
				.expectError(IllegalStateException.class)
				.verify();
	}

	@SuppressWarnings("unchecked")
	private static JdkClientHttpResponse createResponse(Flow.Publisher<List<ByteBuffer>> body) {
		HttpResponse<Flow.Publisher<List<ByteBuffer>>> nativeResponse = mock(HttpResponse.class);
		when(nativeResponse.statusCode()).thenReturn(200);
		when(nativeResponse.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));
		when(nativeResponse.body()).thenReturn(body);
		return new JdkClientHttpResponse(
				nativeResponse, DefaultDataBufferFactory.sharedInstance, new LinkedMultiValueMap<>());
	}

}
