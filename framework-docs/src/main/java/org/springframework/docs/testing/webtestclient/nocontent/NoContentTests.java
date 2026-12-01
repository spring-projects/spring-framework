/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.nocontent;

import org.junit.jupiter.api.Test;

import org.springframework.test.web.reactive.server.WebTestClient;

public class NoContentTests {

	WebTestClient client;

	@Test
	void emptyBody() {
		Person person = new Person("Jane");
		// tag::emptyBody[]
		client.post().uri("/persons")
				.bodyValue(person)
				.exchange()
				.expectStatus().isCreated()
				.expectBody().isEmpty();
		// end::emptyBody[]
	}

	@Test
	void ignoreBody() {
		// tag::ignoreBody[]
		client.get().uri("/persons/123")
				.exchange()
				.expectStatus().isNotFound()
				.expectBody(Void.class);
		// end::ignoreBody[]
	}


	record Person(String name) {

	}

}
