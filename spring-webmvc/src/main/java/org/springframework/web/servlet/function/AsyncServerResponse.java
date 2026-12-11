/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.servlet.function;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

import org.springframework.core.ReactiveAdapter;
import org.springframework.core.ReactiveAdapterRegistry;
import org.springframework.util.Assert;

/**
 * Asynchronous subtype of {@link ServerResponse} that exposes the future
 * response.
 *
 * @author Arjen Poutsma
 * @since 5.3.2
 * @see ServerResponse#async(Object)
 */
public interface AsyncServerResponse extends ServerResponse {

	/**
	 * Block until the future response is obtained.
	 * <p>If this response was created with a timeout of at least one
	 * millisecond, this method waits at most for that timeout; otherwise,
	 * it blocks indefinitely.
	 */
	ServerResponse block();


	// Static creation methods

	/**
	 * Create a {@code AsyncServerResponse} with the given asynchronous response.
	 * Parameter {@code asyncResponse} can be a
	 * {@link CompletableFuture CompletableFuture&lt;ServerResponse&gt;} or
	 * {@link Publisher Publisher&lt;ServerResponse&gt;} (or any
	 * asynchronous producer of a single {@code ServerResponse} that can be
	 * adapted via the {@link ReactiveAdapterRegistry}).
	 * @param asyncResponse a {@code CompletableFuture<ServerResponse>} or
	 * {@code Publisher<ServerResponse>}
	 * @return the asynchronous response
	 */
	static AsyncServerResponse create(Object asyncResponse) {
		return createInternal(asyncResponse, null);
	}

	/**
	 * Create a (built) response with the given asynchronous response.
	 * Parameter {@code asyncResponse} can be a
	 * {@link CompletableFuture CompletableFuture&lt;ServerResponse&gt;} or
	 * {@link Publisher Publisher&lt;ServerResponse&gt;} (or any
	 * asynchronous producer of a single {@code ServerResponse} that can be
	 * adapted via the {@link ReactiveAdapterRegistry}).
	 * <p>A timeout value of zero or less specifies an infinite timeout. Since
	 * the timeout is applied with millisecond precision, a value of less than
	 * one millisecond also specifies an infinite timeout.
	 * @param asyncResponse a {@code CompletableFuture<ServerResponse>} or
	 * {@code Publisher<ServerResponse>}
	 * @param timeout maximum time period to wait for before timing out
	 * @return the asynchronous response
	 */
	static AsyncServerResponse create(Object asyncResponse, Duration timeout) {
		return createInternal(asyncResponse, timeout);
	}

	private static AsyncServerResponse createInternal(Object asyncResponse, @Nullable Duration timeout) {
		Assert.notNull(asyncResponse, "AsyncResponse must not be null");

		CompletableFuture<ServerResponse> futureResponse = toCompletableFuture(asyncResponse);
		if (futureResponse.isDone() &&
				!futureResponse.isCancelled() &&
				!futureResponse.isCompletedExceptionally()) {

			try {
				ServerResponse completedResponse = futureResponse.get();
				return new CompletedAsyncServerResponse(completedResponse);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				// fall through to use DefaultAsyncServerResponse
			}
			catch (ExecutionException ex) {
				// fall through to use DefaultAsyncServerResponse
			}
		}
		return new DefaultAsyncServerResponse(futureResponse, timeout);
	}

	@SuppressWarnings("unchecked")
	private static CompletableFuture<ServerResponse> toCompletableFuture(Object obj) {
		if (obj instanceof CompletableFuture<?> futureResponse) {
			return (CompletableFuture<ServerResponse>) futureResponse;
		}
		else if (DefaultAsyncServerResponse.REACTIVE_STREAMS_PRESENT) {
			ReactiveAdapterRegistry registry = ReactiveAdapterRegistry.getSharedInstance();
			ReactiveAdapter publisherAdapter = registry.getAdapter(obj.getClass());
			if (publisherAdapter != null) {
				Publisher<ServerResponse> publisher = publisherAdapter.toPublisher(obj);
				ReactiveAdapter futureAdapter = registry.getAdapter(CompletableFuture.class);
				if (futureAdapter != null) {
					return (CompletableFuture<ServerResponse>) futureAdapter.fromPublisher(publisher);
				}
			}
		}
		throw new IllegalArgumentException("Asynchronous type not supported: " + obj.getClass());
	}

}

