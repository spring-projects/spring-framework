/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.mockmvc

import org.junit.jupiter.api.Test
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody
import org.springframework.test.web.servlet.client.MockMvcWebTestClient
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.model

class MockMvcTests {

	lateinit var client: WebTestClient

	@Test
	fun withBody() {
		// tag::withBody[]
		// For a response with a body
		val result = client.get().uri("/persons/1")
			.exchange()
			.expectStatus().isOk()
			.expectBody<Person>()
			.returnResult()
		// end::withBody[]

		// tag::assertions[]
		MockMvcWebTestClient.resultActionsFor(result)
			.andExpect(model().attribute("integer", 3))
			.andExpect(model().attribute("string", "a string value"))
		// end::assertions[]
	}

	@Test
	fun withoutBody() {
		// tag::withoutBody[]
		// For a response without a body
		val result = client.get().uri("/path")
			.exchange()
			.expectBody().isEmpty()
		// end::withoutBody[]
	}


	data class Person(val name: String)

}
