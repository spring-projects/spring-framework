/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.workflow;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

public class WebClientWorkflowTests {

	WebTestClient client;

	@Test
	void workflowTest() {
		// tag::test[]
		client.get().uri("/persons/1")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody();
		// end::test[]
	}

	@Test
	void softAssertions() {
		// tag::soft-assertions[]
		client.get().uri("/persons/1")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectAll(
						spec -> spec.expectStatus().isOk(),
						spec -> spec.expectHeader().contentType(MediaType.APPLICATION_JSON)
				);
		// end::soft-assertions[]
	}

	@Test
	void bodyList() {
		Person person = new Person("Jane");
		// tag::body-list[]
		client.get().uri("/persons")
				.exchange()
				.expectStatus().isOk()
				.expectBodyList(Person.class).hasSize(3).contains(person);
		// end::body-list[]
	}

	@Test
	void consumeWith() {
		// tag::consume[]
		client.get().uri("/persons/1")
				.exchange()
				.expectStatus().isOk()
				.expectBody(Person.class)
				.consumeWith(result -> {
					// custom assertions (for example, AssertJ)...
				});
		// end::consume[]
	}

	@Test
	void returnResult() {
		// tag::result[]
		EntityExchangeResult<Person> result = client.get().uri("/persons/1")
				.exchange()
				.expectStatus().isOk()
				.expectBody(Person.class)
				.returnResult();

		Person person = result.getResponseBody();
		HttpHeaders responseHeaders = result.getResponseHeaders();
		// end::result[]
	}


	record Person(String name) {

	}

}
