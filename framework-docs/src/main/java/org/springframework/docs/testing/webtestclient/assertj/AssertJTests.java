/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.assertj;

import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.ExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.reactive.server.assertj.WebTestClientResponse;

import static org.assertj.core.api.Assertions.assertThat;

public class AssertJTests {

	WebTestClient client;

	@Test
	void withSpec() {
		// tag::withSpec[]
		WebTestClient.ResponseSpec spec = client.get().uri("/persons").exchange();

		WebTestClientResponse response = WebTestClientResponse.from(spec);
		assertThat(response).hasStatusOk();
		assertThat(response).hasContentTypeCompatibleWith(MediaType.TEXT_PLAIN);
		// end::withSpec[]
	}

	@Test
	void withResult() {
		// tag::withResult[]
		ExchangeResult result = client.get().uri("/persons").exchange().returnResult();

		WebTestClientResponse response = WebTestClientResponse.from(result);
		assertThat(response).hasStatusOk();
		assertThat(response).hasContentTypeCompatibleWith(MediaType.TEXT_PLAIN);
		// end::withResult[]
	}

}
