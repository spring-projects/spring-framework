/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.webtestclient.contextconfig;

import org.junit.jupiter.api.BeforeEach;

import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringJUnitConfig(WebConfig.class) // Specify the configuration to load
public class WebFluxContextTests {

	WebTestClient client;

	@BeforeEach
	void setUp(ApplicationContext context) { // Inject the configuration
		// Create the `WebTestClient`
		client = WebTestClient.bindToApplicationContext(context).build();
	}
}
