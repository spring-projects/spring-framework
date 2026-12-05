/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.contextconfig

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.ContextHierarchy
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.test.context.web.WebAppConfiguration
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.servlet.client.MockMvcWebTestClient
import org.springframework.web.context.WebApplicationContext

@ExtendWith(SpringExtension::class)
@WebAppConfiguration("classpath:META-INF/web-resources") // Specify the configuration to load
@ContextHierarchy(
	ContextConfiguration(classes = [RootConfig::class]),
	ContextConfiguration(classes = [WebConfig::class])
)
class MockMvcContextTests {

	@Autowired
	lateinit var wac: WebApplicationContext // Inject the configuration

	lateinit var client: WebTestClient

	@BeforeEach
	fun setUp() {
		// Create the `WebTestClient`
		client = MockMvcWebTestClient.bindToApplicationContext(wac).build()
	}
}
