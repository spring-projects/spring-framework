/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.resttestclient.nocontent

import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.client.RestTestClient

class NoContentTests {

	lateinit var client: RestTestClient

	@Test
	fun emptyBody() {
		val person = Person("Jane")
		// tag::emptyBody[]
		client.post().uri("/persons")
			.body(person)
			.exchange()
			.expectStatus().isCreated()
			.expectBody().isEmpty()
		// end::emptyBody[]
	}

	data class Person(val name: String)

}