/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.test.web.servlet.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.JettyClientHttpRequestFactory;
import org.springframework.http.client.ReactorClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Integration tests for {@link RestTestClient} against a live server.
 */
@ParameterizedClass
@MethodSource("clientHttpRequestFactories")
class RestTestClientIntegrationTests {

	static Stream<Arguments> clientHttpRequestFactories() {
		return Stream.of(
				argumentSet("JDK HttpURLConnection", new SimpleClientHttpRequestFactory()),
				argumentSet("Jetty", new JettyClientHttpRequestFactory()),
				argumentSet("JDK HttpClient", new JdkClientHttpRequestFactory()),
				argumentSet("Reactor Netty", new ReactorClientHttpRequestFactory()),
				argumentSet("HttpComponents", new HttpComponentsClientHttpRequestFactory())
		);
	}


	@AutoClose
	private final MockWebServer server = new MockWebServer();

	private final RestTestClient testClient;


	RestTestClientIntegrationTests(ClientHttpRequestFactory requestFactory) throws IOException {
		this.server.start();
		this.testClient = RestTestClient.bindToServer(requestFactory)
				.baseUrl(this.server.url("/").toString())
				.build();
	}

	@Test // gh-35784
	void sequentialRequestsNotConsumingBody() {
		for (int i = 0; i < 10; i++) {
			prepareResponse(builder ->
					builder.setHeader("Content-Type", "text/plain").body("Hello Spring!"));
			this.testClient.get().uri("/").exchange().expectStatus().isOk();
		}
	}

	@Test // gh-37732
	@Timeout(value = 10, unit = TimeUnit.SECONDS)
	void sequentialRequestsWithCompressedBody() throws IOException {
		String body = "x".repeat(4096);
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		try (GZIPOutputStream gzip = new GZIPOutputStream(bos)) {
			gzip.write(body.getBytes(StandardCharsets.UTF_8));
		}
		byte[] compressed = bos.toByteArray();
		for (int i = 0; i < 10; i++) {
			prepareResponse(builder -> builder
					.setHeader("Content-Type", "text/plain")
					.setHeader("Content-Encoding", "gzip")
					.chunkedBody(new Buffer().write(compressed), 1024));
			this.testClient.get().uri("/").exchange().expectStatus().isOk();
		}
	}

	private void prepareResponse(Function<MockResponse.Builder, MockResponse.Builder> f) {
		MockResponse.Builder builder = new MockResponse.Builder();
		this.server.enqueue(f.apply(builder).build());
	}

}
