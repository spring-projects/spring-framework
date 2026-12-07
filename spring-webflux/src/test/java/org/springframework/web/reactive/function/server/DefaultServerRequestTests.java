/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.function.server;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.beans.BeanInstantiationException;
import org.springframework.beans.PropertyPathDepthExceededException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.codec.StringDecoder;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.DecoderHttpMessageReader;
import org.springframework.http.codec.HttpMessageReader;
import org.springframework.http.codec.json.JacksonJsonDecoder;
import org.springframework.http.codec.multipart.FormFieldPart;
import org.springframework.http.codec.multipart.Part;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ServerWebInputException;
import org.springframework.web.server.UnsupportedMediaTypeStatusException;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest;
import org.springframework.web.testfixture.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.InstanceOfAssertFactories.throwable;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.springframework.web.reactive.function.BodyExtractors.toMono;

/**
 * Tests for {@link DefaultServerRequest} and {@link ServerRequest}.
 *
 * @author Arjen Poutsma
 * @author Brian Clozel
 */
class DefaultServerRequestTests {

	private final List<HttpMessageReader<?>> messageReaders = Arrays.asList(
			new DecoderHttpMessageReader<>(new JacksonJsonDecoder()),
			new DecoderHttpMessageReader<>(StringDecoder.allMimeTypes()));


	@Test
	void method() {
		HttpMethod method = HttpMethod.HEAD;
		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(method, "https://example.com")),
				this.messageReaders);

		assertThat(request.method()).isEqualTo(method);
	}

	@Test
	void uri() {
		URI uri = URI.create("https://example.com");

		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.GET, uri)),
				this.messageReaders);

		assertThat(request.uri()).isEqualTo(uri);
	}

	@Test
	void uriBuilder() throws URISyntaxException {
		URI uri = new URI("http", "localhost", "/path", "a=1", null);
		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.GET, uri)),
				this.messageReaders);


		URI result = request.uriBuilder().build();
		assertThat(result.getScheme()).isEqualTo("http");
		assertThat(result.getHost()).isEqualTo("localhost");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
		assertThat(result.getQuery()).isEqualTo("a=1");
	}

	@Test
	void attribute() {
		MockServerWebExchange exchange = MockServerWebExchange.from(
				MockServerHttpRequest.method(HttpMethod.GET, "https://example.com"));
		exchange.getAttributes().put("foo", "bar");

		DefaultServerRequest request = new DefaultServerRequest(exchange, messageReaders);

		assertThat(request.attribute("foo")).contains("bar");
	}

	@Test
	void queryParams() {
		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.GET, "https://example.com?foo=bar")),
				this.messageReaders);

		assertThat(request.queryParam("foo")).contains("bar");
	}

	@Test
	void emptyQueryParam() {
		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.GET, "https://example.com?foo")),
				this.messageReaders);

		assertThat(request.queryParam("foo")).contains("");
	}

	@Test
	void absentQueryParam() {
		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.GET, "https://example.com?foo")),
				this.messageReaders);

		assertThat(request.queryParam("bar")).isNotPresent();
	}

	@Test
	void pathVariable() {
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("https://example.com"));
		Map<String, String> pathVariables = Collections.singletonMap("foo", "bar");
		exchange.getAttributes().put(RouterFunctions.URI_TEMPLATE_VARIABLES_ATTRIBUTE, pathVariables);

		DefaultServerRequest request = new DefaultServerRequest(exchange, messageReaders);

		assertThat(request.pathVariable("foo")).isEqualTo("bar");
	}


	@Test
	void pathVariableNotFound() {
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("https://example.com"));
		Map<String, String> pathVariables = Collections.singletonMap("foo", "bar");
		exchange.getAttributes().put(RouterFunctions.URI_TEMPLATE_VARIABLES_ATTRIBUTE, pathVariables);

		DefaultServerRequest request = new DefaultServerRequest(exchange, messageReaders);

		assertThatIllegalArgumentException().isThrownBy(() ->
				request.pathVariable("baz"));
	}

	@Test
	void pathVariables() {
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("https://example.com"));
		Map<String, String> pathVariables = Collections.singletonMap("foo", "bar");
		exchange.getAttributes().put(RouterFunctions.URI_TEMPLATE_VARIABLES_ATTRIBUTE, pathVariables);

		DefaultServerRequest request = new DefaultServerRequest(exchange, messageReaders);

		assertThat(request.pathVariables()).isEqualTo(pathVariables);
	}

	@Test
	void header() {
		HttpHeaders httpHeaders = new HttpHeaders();
		List<MediaType> accept =
				Collections.singletonList(MediaType.APPLICATION_JSON);
		httpHeaders.setAccept(accept);
		List<Charset> acceptCharset = Collections.singletonList(StandardCharsets.UTF_8);
		httpHeaders.setAcceptCharset(acceptCharset);
		long contentLength = 42L;
		httpHeaders.setContentLength(contentLength);
		MediaType contentType = MediaType.TEXT_PLAIN;
		httpHeaders.setContentType(contentType);
		InetSocketAddress host = InetSocketAddress.createUnresolved("localhost", 80);
		httpHeaders.setHost(host);
		List<HttpRange> range = Collections.singletonList(HttpRange.createByteRange(0, 42));
		httpHeaders.setRange(range);

		DefaultServerRequest request = new DefaultServerRequest(
				MockServerWebExchange.from(MockServerHttpRequest
						.method(HttpMethod.GET, "https://example.com?foo=bar")
						.headers(httpHeaders)),
				this.messageReaders);

		ServerRequest.Headers headers = request.headers();
		assertThat(headers.accept()).isEqualTo(accept);
		assertThat(headers.acceptCharset()).isEqualTo(acceptCharset);
		assertThat(headers.contentLength()).isEqualTo(OptionalLong.of(contentLength));
		assertThat(headers.contentType()).contains(contentType);
		assertThat(headers.header(HttpHeaders.CONTENT_TYPE)).containsExactly(MediaType.TEXT_PLAIN_VALUE);
		assertThat(headers.firstHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.TEXT_PLAIN_VALUE);
		assertThat(headers.asHttpHeaders()).isEqualTo(httpHeaders);
	}

	@Test
	void cookies() {
		HttpCookie cookie = new HttpCookie("foo", "bar");
		MockServerWebExchange exchange = MockServerWebExchange.from(
				MockServerHttpRequest.method(HttpMethod.GET, "https://example.com").cookie(cookie));

		DefaultServerRequest request = new DefaultServerRequest(exchange, messageReaders);

		MultiValueMap<String, HttpCookie> expected = new LinkedMultiValueMap<>();
		expected.add("foo", cookie);

		assertThat(request.cookies()).isEqualTo(expected);

	}

	@Nested
	class BodyTests {

		@Test
		void body() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);

			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			Mono<String> resultMono = request.body(toMono(String.class));
			assertThat(resultMono.block()).isEqualTo("foo");
		}

		@Test
		void bodyToMono() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			Mono<String> resultMono = request.bodyToMono(String.class);
			assertThat(resultMono.block()).isEqualTo("foo");
		}

		@Test
		void bodyToMonoParameterizedTypeReference() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			ParameterizedTypeReference<String> typeReference = new ParameterizedTypeReference<>() {
			};
			Mono<String> resultMono = request.bodyToMono(typeReference);
			assertThat(resultMono.block()).isEqualTo("foo");
		}

		@Test
		void bodyToMonoDecodingException() {
			byte[] bytes = "{\"invalid\":\"json\" ".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.APPLICATION_JSON);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.POST, "https://example.com/invalid")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			Mono<Map<String, String>> resultMono = request.bodyToMono(
					new ParameterizedTypeReference<>() {});
			StepVerifier.create(resultMono)
					.expectError(ServerWebInputException.class)
					.verify();
		}

		@Test
		void bodyToFlux() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			Flux<String> resultFlux = request.bodyToFlux(String.class);
			assertThat(resultFlux.collectList().block()).isEqualTo(Collections.singletonList("foo"));
		}

		@Test
		void bodyToFluxParameterizedTypeReference() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = new DefaultServerRequest(MockServerWebExchange.from(mockRequest), messageReaders);

			ParameterizedTypeReference<String> typeReference = new ParameterizedTypeReference<>() {
			};
			Flux<String> resultFlux = request.bodyToFlux(typeReference);
			assertThat(resultFlux.collectList().block()).isEqualTo(Collections.singletonList("foo"));
		}

		@Test
		void bodyUnacceptable() {
			byte[] bytes = "foo".getBytes(StandardCharsets.UTF_8);
			DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
			Flux<DataBuffer> body = Flux.just(dataBuffer);

			HttpHeaders httpHeaders = new HttpHeaders();
			httpHeaders.setContentType(MediaType.TEXT_PLAIN);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.GET, "https://example.com?foo=bar")
					.headers(httpHeaders)
					.body(body);
			DefaultServerRequest request = createRequest(mockRequest);

			Flux<String> resultFlux = request.bodyToFlux(String.class);
			StepVerifier.create(resultFlux)
					.expectError(UnsupportedMediaTypeStatusException.class)
					.verify();
		}

	}


	@Test
	void formData() {
		byte[] bytes = "foo=bar&baz=qux".getBytes(StandardCharsets.UTF_8);
		DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
		Flux<DataBuffer> body = Flux.just(dataBuffer);

		HttpHeaders httpHeaders = new HttpHeaders();
		httpHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
		MockServerHttpRequest mockRequest = MockServerHttpRequest
				.method(HttpMethod.GET, "https://example.com")
				.headers(httpHeaders)
				.body(body);
		DefaultServerRequest request = createRequest(mockRequest);

		Mono<MultiValueMap<String, String>> resultData = request.formData();
		StepVerifier.create(resultData)
				.consumeNextWith(formData -> {
					assertThat(formData).hasSize(2);
					assertThat(formData.getFirst("foo")).isEqualTo("bar");
					assertThat(formData.getFirst("baz")).isEqualTo("qux");
				})
				.verifyComplete();
	}

	@Test
	void multipartData() {
		String data = """
				--12345
				Content-Disposition: form-data; name="foo"

				bar
				--12345
				Content-Disposition: form-data; name="baz"

				qux
				--12345--
				""".replace("\n", "\r\n");
		byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
		DefaultDataBuffer dataBuffer = DefaultDataBufferFactory.sharedInstance.wrap(ByteBuffer.wrap(bytes));
		Flux<DataBuffer> body = Flux.just(dataBuffer);

		HttpHeaders httpHeaders = new HttpHeaders();
		httpHeaders.set(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=12345");
		MockServerHttpRequest mockRequest = MockServerHttpRequest
				.method(HttpMethod.GET, "https://example.com")
				.headers(httpHeaders)
				.body(body);
		DefaultServerRequest request = createRequest(mockRequest);

		Mono<MultiValueMap<String, Part>> resultData = request.multipartData();
		StepVerifier.create(resultData)
				.consumeNextWith(formData -> {
					assertThat(formData).hasSize(2);
					assertThat(formData.getFirst("foo")).asInstanceOf(type(FormFieldPart.class))
							.extracting(FormFieldPart::value).isEqualTo("bar");
					assertThat(formData.getFirst("baz")).asInstanceOf(type(FormFieldPart.class))
							.extracting(FormFieldPart::value).isEqualTo("qux");
				})
				.verifyComplete();
	}

	@Test  // gh-37844
	void bindToPropertiesWithNestingDepthExceeded() {
		DefaultServerRequest request = createRequest(
				MockServerHttpRequest.get("https://example.com?foo.bar=FOO").build());

		Mono<PropertyInjection> result =
				request.bind(PropertyInjection.class, binder -> binder.setMaxNestedPathDepth(0));

		StepVerifier.create(result)
				.consumeErrorWith(ex -> assertNestingDepthExceeded(ex, PropertyPathDepthExceededException.class))
				.verify();
	}

	@Test  // gh-37844
	void bindToConstructorWithNestingDepthExceeded() {
		DefaultServerRequest request = createRequest(
				MockServerHttpRequest.get("https://example.com?next.value=enigma").build());

		Mono<Node> result = request.bind(Node.class, binder -> binder.setMaxNestedConstructorDepth(0));

		StepVerifier.create(result)
				.consumeErrorWith(ex -> assertNestingDepthExceeded(ex, BeanInstantiationException.class))
				.verify();
	}

	private static void assertNestingDepthExceeded(Throwable ex, Class<? extends Throwable> causeType) {
		assertThat(ex)
				.asInstanceOf(throwable(ServerWebInputException.class))
				.hasCauseExactlyInstanceOf(causeType)
				.returns(HttpStatus.BAD_REQUEST, ServerWebInputException::getStatusCode)
				.returns("Nesting depth of request parameter exceeds the maximum", ServerWebInputException::getReason)
				.returns(null, ServerWebInputException::getMethodParameter);
	}

	private DefaultServerRequest createRequest(MockServerHttpRequest mockRequest) {
		return new DefaultServerRequest(MockServerWebExchange.from(mockRequest), Collections.emptyList());
	}


	@Nested
	class CheckNotModifiedTests {

		@Test
		void ifMatchWildcardShouldMatchWhenETagPresent() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.header(HttpHeaders.IF_MATCH, "*").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"SomeETag\"");

			StepVerifier.create(result)
					.verifyComplete();
		}

		@Test
		void ifMatchWildcardShouldMatchWhenETagMissing() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.header(HttpHeaders.IF_MATCH, "*").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("");

			StepVerifier.create(result)
					.assertNext(assertPreconditionFailed())
					.verifyComplete();
		}

		@Test
		void ifMatchValueShouldMatchWhenETagMatches() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.header(HttpHeaders.IF_MATCH, "\"first\"", "\"second\"").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"second\"");

			StepVerifier.create(result).verifyComplete();
		}

		@Test
		void ifMatchValueShouldNotMatchWhenETagDoesNotMatch() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.header(HttpHeaders.IF_MATCH, "\"first\"", "\"second\"").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"third\"");

			StepVerifier.create(result)
					.assertNext(assertPreconditionFailed())
					.verifyComplete();
		}

		@Test
		void ifMatchValueShouldUseStrongComparison() {
			String eTag = "\"spring\"";
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.header(HttpHeaders.IF_MATCH, "W/" + eTag).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(eTag);

			StepVerifier.create(result)
					.assertNext(assertPreconditionFailed())
					.verifyComplete();
		}

		@Test
		void ifMatchShouldOnlyBeConsideredForUnsafeMethods() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.get("/")
					.header(HttpHeaders.IF_MATCH, "*").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"spring\"");

			StepVerifier.create(result).verifyComplete();
		}

		@Test
		void ifUnModifiedSinceShouldMatchValueWhenLater() {
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			Instant oneMinuteAgo = now.minus(1, ChronoUnit.MINUTES);
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.ifUnmodifiedSince(now.toEpochMilli()).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(oneMinuteAgo);

			StepVerifier.create(result).verifyComplete();
		}

		@Test
		void ifUnModifiedSinceShouldNotMatchValueWhenEarlier() {
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			Instant oneMinuteAgo = now.minus(1, ChronoUnit.MINUTES);
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.ifUnmodifiedSince(oneMinuteAgo.toEpochMilli()).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now);

			StepVerifier.create(result)
					.assertNext(assertPreconditionFailed())
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchShouldMatchIdenticalETagValue(String method) {
			String eTag = "\"Foo\"";
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch(eTag).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(eTag, null))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchShouldMatchETagWithSeparatorChar(String method) {
			String eTag = "\"Foo, Bar\"";
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch(eTag).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(eTag, null))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchShouldNotMatchDifferentETag(String method) {
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch("Bar").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"Foo\"");

			StepVerifier.create(result).verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchShouldMatchPaddedETag(String method) {
			String eTag = "Foo";
			String paddedEtag = String.format("\"%s\"", eTag);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch(paddedEtag).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(paddedEtag, null))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchValueShouldUseWeakComparison(String method) {
			String eTag = "\"spring\"";
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch("W/" + eTag).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(eTag, null))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifNoneMatchShouldIgnoreWildcard(String method) {
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch("*").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"spring\"");
			StepVerifier.create(result).verifyComplete();
		}

		@Test
		void ifNoneMatchShouldRejectWildcardForUnsafeMethods() {
			MockServerHttpRequest mockRequest = MockServerHttpRequest.put("/")
					.ifNoneMatch("*").build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified("\"spring\"");
			StepVerifier.create(result)
					.assertNext(assertPreconditionFailed())
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifModifiedSinceShouldMatchIfDatesEqual(String method) {
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifModifiedSince(now.toEpochMilli()).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now);

			StepVerifier.create(result)
					.assertNext(assertNotModified(null, now))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void ifModifiedSinceShouldNotMatchIfDateAfter(String method) {
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			Instant oneMinuteAgo = now.minus(1, ChronoUnit.MINUTES);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifModifiedSince(oneMinuteAgo.toEpochMilli()).build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now);

			StepVerifier.create(result).verifyComplete();
		}

		@SafeHttpMethodsTest
		void IfNoneMatchAndIfNotModifiedSinceShouldMatchWhenSameETagAndDate(String method) {
			String eTag = "\"Foo\"";
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch(eTag).ifModifiedSince(now.toEpochMilli())
					.build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now, eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(eTag, now))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void IfNoneMatchAndIfNotModifiedSinceShouldMatchWhenSameETagAndLaterDate(String method) {
			String eTag = "\"Foo\"";
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			Instant oneMinuteAgo = now.minus(1, ChronoUnit.MINUTES);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch(eTag).ifModifiedSince(oneMinuteAgo.toEpochMilli())
					.build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now, eTag);

			StepVerifier.create(result)
					.assertNext(assertNotModified(eTag, now))
					.verifyComplete();
		}

		@SafeHttpMethodsTest
		void IfNoneMatchAndIfNotModifiedSinceShouldNotMatchWhenDifferentETag(String method) {
			Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
			MockServerHttpRequest mockRequest = MockServerHttpRequest
					.method(HttpMethod.valueOf(method), "/")
					.ifNoneMatch("\"Bar\"").ifModifiedSince(now.toEpochMilli())
					.build();
			DefaultServerRequest request = createRequest(mockRequest);
			Mono<ServerResponse> result = request.checkNotModified(now, "\"Foo\"");

			StepVerifier.create(result).verifyComplete();
		}

		private Consumer<ServerResponse> assertPreconditionFailed() {
			return serverResponse -> assertThat(serverResponse.statusCode()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
		}

		private Consumer<ServerResponse> assertNotModified(@Nullable String eTag, @Nullable Instant lastModified) {
			return serverResponse -> {
				assertThat(serverResponse.statusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
				if (eTag != null) {
					assertThat(serverResponse.headers().getETag()).isEqualTo(eTag);
				}
				if (lastModified != null) {
					assertThat(serverResponse.headers().getLastModified()).isEqualTo(lastModified.toEpochMilli());
				}
			};
		}

		@Retention(RetentionPolicy.RUNTIME)
		@Target(ElementType.METHOD)
		@ParameterizedTest(name = "[{index}] {0}")
		@ValueSource(strings = {"GET", "HEAD"})
		@interface SafeHttpMethodsTest {
		}

	}


	@SuppressWarnings("unused")
	private static final class PropertyInjection {

		private @Nullable String foo;

		public @Nullable String getFoo() {
			return this.foo;
		}

		public void setFoo(@Nullable String foo) {
			this.foo = foo;
		}
	}


	private record Node(@Nullable Node next, @Nullable String value) {
	}

}
