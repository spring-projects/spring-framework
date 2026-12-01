/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.assertj

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.assertj.WebTestClientResponse

class AssertJTests {

	lateinit var client: WebTestClient

	@Test
	fun withSpec() {
		// tag::withSpec[]
		val spec = client.get().uri("/persons").exchange()

		val response = WebTestClientResponse.from(spec)
		assertThat(response).hasStatusOk()
		assertThat(response).hasContentTypeCompatibleWith(MediaType.TEXT_PLAIN)
		// end::withSpec[]
	}

	@Test
	fun withResult() {
		// tag::withResult[]
		val result = client.get().uri("/persons").exchange().returnResult()

		val response = WebTestClientResponse.from(result)
		assertThat(response).hasStatusOk()
		assertThat(response).hasContentTypeCompatibleWith(MediaType.TEXT_PLAIN)
		// end::withResult[]
	}

}
