/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.stream

import org.junit.jupiter.api.Test
import org.springframework.http.MediaType.TEXT_EVENT_STREAM
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.returnResult
import reactor.test.StepVerifier

class StreamingTests {

	lateinit var client: WebTestClient

	@Test
	fun streamingResponse() {
		// tag::fluxExchangeResult[]
		val result = client.get().uri("/events")
			.accept(TEXT_EVENT_STREAM)
			.exchange()
			.expectStatus().isOk()
			.returnResult<Event>()
		// end::fluxExchangeResult[]
		val firstEvent = Event(1)

		// tag::stepVerifier[]
		val eventFlux = result.getResponseBody()

		StepVerifier.create(eventFlux)
			.expectNext(firstEvent)
			.expectNextCount(4)
			.consumeNextWith {
				// custom assertions (for example, AssertJ)...
			}
			.thenCancel()
			.verify()
		// end::stepVerifier[]
	}


	data class Event(val id: Long)

}
