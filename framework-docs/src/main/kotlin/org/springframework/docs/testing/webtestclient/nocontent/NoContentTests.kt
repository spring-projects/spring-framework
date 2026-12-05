/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.nocontent

import org.junit.jupiter.api.Test
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody

class NoContentTests {

	lateinit var client: WebTestClient

	@Test
	fun emptyBody() {
		val person = Person("Jane")
		// tag::emptyBody[]
		client.post().uri("/persons")
			.bodyValue(person)
			.exchange()
			.expectStatus().isCreated()
			.expectBody().isEmpty()
		// end::emptyBody[]
	}

	@Test
	fun ignoreBody() {
		// tag::ignoreBody[]
		client.get().uri("/persons/123")
			.exchange()
			.expectStatus().isNotFound()
			.expectBody<Void>()
		// end::ignoreBody[]
	}


	data class Person(val name: String)

}
