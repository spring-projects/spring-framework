/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.test.web.servlet.htmlunit;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

import org.htmlunit.FailingHttpStatusCodeException;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.WebResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Integration tests for {@link MockMvcWebConnection}.
 *
 * @author Rob Winch
 * @since 4.2
 */
class MockMvcWebConnectionTests {

	private final WebClient webClient = new WebClient();

	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
			new HelloController(), new ForwardController(), new AsyncController()).build();


	@Test
	void contextPathNull() throws IOException {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient, null));
		Page page = this.webClient.getPage("http://localhost/context/a");
		assertThat(page.getWebResponse().getStatusCode()).isEqualTo(200);
	}

	@Test
	void contextPathExplicit() throws IOException {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient, "/context"));
		Page page = this.webClient.getPage("http://localhost/context/a");
		assertThat(page.getWebResponse().getStatusCode()).isEqualTo(200);
	}

	@Test
	void contextPathEmpty() {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient, ""));
		// Empty context path (root context) should not match to a URL with a context path
		assertThatExceptionOfType(FailingHttpStatusCodeException.class)
				.isThrownBy(() -> this.webClient.getPage("http://localhost/context/a"))
				.satisfies(ex -> assertThat(ex.getStatusCode()).isEqualTo(404));

		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient));
		// No context is the same providing an empty context path
		assertThatExceptionOfType(FailingHttpStatusCodeException.class)
				.isThrownBy(() -> this.webClient.getPage("http://localhost/context/a"))
				.satisfies(ex -> assertThat(ex.getStatusCode()).isEqualTo(404));
	}

	@Test
	void forward() throws IOException {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient, ""));
		Page page = this.webClient.getPage("http://localhost/forward");
		assertThat(page.getWebResponse().getContentAsString()).isEqualTo("hello");
	}

	@ParameterizedTest
	@ValueSource(strings = {"/async", "/nestedAsync", "/asyncForward"})
	void asyncResponse(String path) throws IOException {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient));
		Page page = this.webClient.getPage("http://localhost" + path);
		WebResponse response = page.getWebResponse();
		assertThat(response.getStatusCode()).isEqualTo(202);
		assertThat(response.getContentAsString()).isEqualTo("accepted");
	}

	@Test
	void asyncException() {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient));
		assertThatExceptionOfType(FailingHttpStatusCodeException.class)
				.isThrownBy(() -> this.webClient.getPage("http://localhost/asyncError"))
				.satisfies(ex -> {
					assertThat(ex.getStatusCode()).isEqualTo(409);
					assertThat(ex.getStatusMessage()).isEqualTo("Already submitted");
				});
	}

	@Test
	void infiniteForward() {
		this.webClient.setWebConnection(new MockMvcWebConnection(this.mockMvc, this.webClient, ""));
		assertThatIllegalStateException()
				.isThrownBy(() -> this.webClient.getPage("http://localhost/infiniteForward"))
				.withMessage("Forwarded 100 times in a row, potential infinite forward loop");
	}

	@Test
	void contextPathDoesNotStartWithSlash() {
		assertThatIllegalArgumentException().isThrownBy(() ->
				new MockMvcWebConnection(this.mockMvc, this.webClient, "context"));
	}

	@Test
	void contextPathEndsWithSlash() {
		assertThatIllegalArgumentException().isThrownBy(() ->
				new MockMvcWebConnection(this.mockMvc, this.webClient, "/context/"));
	}


	@Controller
	private static class AsyncController {

		@GetMapping("/async")
		DeferredResult<ResponseEntity<String>> async() {
			DeferredResult<ResponseEntity<String>> result = new DeferredResult<>();
			result.setResult(ResponseEntity.accepted().body("accepted"));
			return result;
		}

		@GetMapping("/asyncForward")
		Callable<String> asyncForward() {
			return () -> "forward:/async";
		}

		@GetMapping("/nestedAsync")
		Callable<DeferredResult<ResponseEntity<String>>> nestedAsync() {
			return this::async;
		}

		@GetMapping("/asyncError")
		CompletableFuture<String> asyncError() {
			return CompletableFuture.failedFuture(
					new ResponseStatusException(HttpStatus.CONFLICT, "Already submitted"));
		}
	}

}
