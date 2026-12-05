/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.clientconfig

import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.client.ApiVersionInserter

class ClientConfigTests {

	lateinit var client: WebTestClient

	fun configureClient() {
		// tag::snippet[]
		client = WebTestClient.bindToController(TestController())
			.configureClient()
			.baseUrl("/test")
			.apiVersionInserter(ApiVersionInserter.useHeader("API-Version"))
			.build()
		// end::snippet[]
	}


	class TestController

}
