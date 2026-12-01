/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.stream;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import org.springframework.test.web.reactive.server.FluxExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.springframework.http.MediaType.TEXT_EVENT_STREAM;

public class StreamingTests {

	WebTestClient client;

	@Test
	void streamingResponse() {
		// tag::fluxExchangeResult[]
		FluxExchangeResult<Event> result = client.get().uri("/events")
				.accept(TEXT_EVENT_STREAM)
				.exchange()
				.expectStatus().isOk()
				.returnResult(Event.class);
		// end::fluxExchangeResult[]

		Event firstEvent = new Event(1);

		// tag::stepVerifier[]
		Flux<Event> eventFlux = result.getResponseBody();

		StepVerifier.create(eventFlux)
				.expectNext(firstEvent)
				.expectNextCount(4)
				.consumeNextWith(event -> {
					// custom assertions (for example, AssertJ)...
				})
				.thenCancel()
				.verify();
		// end::stepVerifier[]
	}


	record Event(long id) {

	}

}
