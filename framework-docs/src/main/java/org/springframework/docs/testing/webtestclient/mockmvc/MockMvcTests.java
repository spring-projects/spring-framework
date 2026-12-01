/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.mockmvc;

import org.junit.jupiter.api.Test;

import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.servlet.client.MockMvcWebTestClient;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;

public class MockMvcTests {

	WebTestClient client;

	@Test
	void withBody() throws Exception {
		// tag::withBody[]
		// For a response with a body
		EntityExchangeResult<Person> result = client.get().uri("/persons/1")
				.exchange()
				.expectStatus().isOk()
				.expectBody(Person.class)
				.returnResult();
		// end::withBody[]

		// tag::assertions[]
		MockMvcWebTestClient.resultActionsFor(result)
				.andExpect(model().attribute("integer", 3))
				.andExpect(model().attribute("string", "a string value"));
		// end::assertions[]
	}

	@Test
	void withoutBody() {
		// tag::withoutBody[]
		// For a response without a body
		EntityExchangeResult<Void> result = client.get().uri("/path")
				.exchange()
				.expectBody().isEmpty();
		// end::withoutBody[]
	}


	record Person(String name) {

	}

}
