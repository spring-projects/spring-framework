/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.servlet.function.support;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import reactor.core.publisher.Sinks;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.StandardServletAsyncWebRequest;
import org.springframework.web.context.request.async.WebAsyncManager;
import org.springframework.web.context.request.async.WebAsyncUtils;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import org.springframework.web.testfixture.servlet.MockAsyncContext;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;
import org.springframework.web.testfixture.servlet.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests for {@link HandlerFunctionAdapter}.
 *
 * @author Rossen Stoyanchev
 */
class HandlerFunctionAdapterTests {

	private final MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/");

	private final MockHttpServletResponse servletResponse = new MockHttpServletResponse();

	private final HandlerFunctionAdapter adapter = new HandlerFunctionAdapter();


	@BeforeEach
	void setUp() {
		this.servletRequest.setAttribute(RouterFunctions.REQUEST_ATTRIBUTE,
				ServerRequest.create(this.servletRequest,
						List.of(new StringHttpMessageConverter(), new ResourceHttpMessageConverter())));
	}


	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void futureErrorDispatchesErrorHandlerFailure(boolean asyncResponse) throws Exception {
		this.servletRequest.setAsyncSupported(true);
		CompletableFuture<ServerResponse> future = new CompletableFuture<>();
		AssertionError failure = new AssertionError("error handler failed");
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.<ServerResponse>ofErrorHandler(
				IllegalArgumentException.class::isInstance, (error, request) -> {
					throw failure;
				})
				.apply(request -> (asyncResponse ? ServerResponse.async(future) : ServerResponse.ok().body(future)));

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		future.completeExceptionally(new CompletionException(new IllegalArgumentException()));
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");
		assertThatThrownBy(() -> this.adapter.handle(this.servletRequest, this.servletResponse, handler))
				.isInstanceOf(ServletException.class)
				.cause()
				.isSameAs(failure);
	}

	@Test
	void futureBodyDispatchesWriteFailure() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		CompletableFuture<InputStreamResource> future = new CompletableFuture<>();
		IllegalStateException failure = new IllegalStateException("cannot open resource");
		HandlerFunction<ServerResponse> handler = request -> ServerResponse.ok().body(future);

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		future.complete(new InputStreamResource(() -> {
			throw failure;
		}));
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");
		assertThatThrownBy(() -> this.adapter.handle(this.servletRequest, this.servletResponse, handler))
				.isSameAs(failure);
	}

	@Test
	void futureBodyDispatchesWriteError() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		CompletableFuture<InputStreamResource> future = new CompletableFuture<>();
		AssertionError failure = new AssertionError("cannot open resource");
		HandlerFunction<ServerResponse> handler = request -> ServerResponse.ok().body(future);

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		future.complete(new InputStreamResource(() -> {
			throw failure;
		}));
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");
		assertThatThrownBy(() -> this.adapter.handle(this.servletRequest, this.servletResponse, handler))
				.isInstanceOf(ServletException.class)
				.cause()
				.isSameAs(failure);
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void futureBodyRendersFallbackViewOnWriteFailure(boolean checked) throws Exception {
		this.servletRequest.setAsyncSupported(true);
		CompletableFuture<InputStreamResource> future = new CompletableFuture<>();
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.ofErrorHandler(
				error -> error instanceof IOException || error instanceof CompletionException,
				(error, request) -> ServerResponse.badRequest().render("error", Map.of("reason", error.getMessage())))
				.apply(request -> ServerResponse.ok().body(future));

		assertThat(this.adapter.handle(this.servletRequest, this.servletResponse, handler)).isNull();
		future.complete(new InputStreamResource(() -> {
			if (checked) {
				throw new IOException("cannot open resource");
			}
			throw new CompletionException("cannot open resource", new IllegalStateException());
		}));
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");

		ModelAndView result = this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		assertThat(result).isNotNull();
		assertThat(result.getViewName()).isEqualTo("error");
		assertThat(result.getModel()).containsEntry("reason", "cannot open resource");
		assertThat(this.servletResponse.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
	}

	@Test
	void futureBodyIgnoresFailureAfterRequestCompletion() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		CompletableFuture<String> future = new CompletableFuture<>();
		Predicate<Throwable> predicate = mock();
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.ofErrorHandler(predicate,
				(error, request) -> ServerResponse.badRequest().build())
				.apply(request -> ServerResponse.ok().body(future));

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		asyncContext.complete();
		future.completeExceptionally(new IllegalArgumentException());
		verifyNoInteractions(predicate);
		assertThat(asyncContext.getDispatchedPath()).isNull();
	}

	@Test
	void publisherErrorRendersFallbackViewOnDispatch() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		Sinks.One<String> body = Sinks.one();
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.ofErrorHandler(
				IllegalArgumentException.class::isInstance,
				(error, request) -> ServerResponse.badRequest().render("error", Map.of("reason", error.getMessage())))
				.apply(request -> ServerResponse.ok().body(body.asMono()));

		assertThat(this.adapter.handle(this.servletRequest, this.servletResponse, handler)).isNull();
		body.emitError(new IllegalArgumentException("invalid input"), Sinks.EmitFailureHandler.FAIL_FAST);
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");

		ModelAndView result = this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		assertThat(result).isNotNull();
		assertThat(result.getViewName()).isEqualTo("error");
		assertThat(result.getModel()).containsEntry("reason", "invalid input");
		assertThat(this.servletResponse.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
	}

	@Test
	void publisherErrorDispatchesErrorHandlerFailure() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		Sinks.One<String> body = Sinks.one();
		IllegalStateException failure = new IllegalStateException("error handler failed");
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.<ServerResponse>ofErrorHandler(
				IllegalArgumentException.class::isInstance, (error, request) -> {
					throw failure;
				})
				.apply(request -> ServerResponse.ok().body(body.asMono()));

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		body.emitError(new IllegalArgumentException(), Sinks.EmitFailureHandler.FAIL_FAST);
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");
		assertThatThrownBy(() -> this.adapter.handle(this.servletRequest, this.servletResponse, handler))
				.isSameAs(failure);
	}

	@Test
	void publisherErrorDispatchesOriginalErrorWhenNoErrorHandlerMatches() throws Exception {
		this.servletRequest.setAsyncSupported(true);
		Sinks.One<String> body = Sinks.one();
		IllegalArgumentException error = new IllegalArgumentException("invalid input");
		HandlerFunction<ServerResponse> handler = HandlerFilterFunction.ofErrorHandler(
				IllegalStateException.class::isInstance,
				(ex, request) -> ServerResponse.badRequest().build())
				.apply(request -> ServerResponse.ok().body(body.asMono()));

		this.adapter.handle(this.servletRequest, this.servletResponse, handler);
		body.emitError(error, Sinks.EmitFailureHandler.FAIL_FAST);
		MockAsyncContext asyncContext = (MockAsyncContext) this.servletRequest.getAsyncContext();
		assertThat(asyncContext.getDispatchedPath()).isEqualTo("/");
		assertThatThrownBy(() -> this.adapter.handle(this.servletRequest, this.servletResponse, handler))
				.isSameAs(error);
	}

	@Test
	void asyncRequestNotUsable() throws Exception {

		HandlerFunction<?> handler = request -> ServerResponse.sse(sseBuilder -> {
			try {
				sseBuilder.data("data 1");
				sseBuilder.data("data 2");
			}
			catch (IOException ex) {
				throw new RuntimeException(ex);
			}
		});

		this.servletRequest.setAsyncSupported(true);

		HttpServletResponse mockServletResponse = mock(HttpServletResponse.class);
		doThrow(new IOException("Broken pipe")).when(mockServletResponse).getOutputStream();

		// Use of response should be rejected
		assertThatThrownBy(() -> adapter.handle(servletRequest, mockServletResponse, handler))
				.hasRootCauseInstanceOf(IOException.class)
				.hasRootCauseMessage("Broken pipe");
	}

	@Test
	void asyncRequestNotUsableOnAsyncDispatch() throws Exception {

		HandlerFunction<?> handler = request -> ServerResponse.ok().body("body");

		// Put AsyncWebRequest in ERROR state
		StandardServletAsyncWebRequest asyncRequest = new StandardServletAsyncWebRequest(servletRequest, servletResponse);
		asyncRequest.onError(new AsyncEvent(new MockAsyncContext(servletRequest, servletResponse), new Exception()));

		// Set it as the current AsyncWebRequest, from the initial REQUEST dispatch
		WebAsyncManager asyncManager = WebAsyncUtils.getAsyncManager(servletRequest);
		asyncManager.setAsyncWebRequest(asyncRequest);

		// Use of response should be rejected
		assertThatThrownBy(() -> adapter.handle(servletRequest, servletResponse, handler))
				.isInstanceOf(AsyncRequestNotUsableException.class);
	}

}
