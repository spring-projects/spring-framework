/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.function.client;

import java.net.URI;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link WebClientUtils#getRequestDescription}.
 *
 * @author Park Dong-Yun
 */
class WebClientUtilsTests {

	@Test
	void stripsQueryParams() {
		URI uri = URI.create("https://api.example.com/search?q=test&page=1");
		assertThat(WebClientUtils.getRequestDescription(HttpMethod.GET, uri))
				.isEqualTo("GET https://api.example.com/search");
	}

	@Test
	void prefixesHttpMethod() {
		URI uri = URI.create("https://host/resource?v=1");
		assertThat(WebClientUtils.getRequestDescription(HttpMethod.POST, uri))
				.startsWith("POST ");
		assertThat(WebClientUtils.getRequestDescription(HttpMethod.DELETE, uri))
				.startsWith("DELETE ");
	}

}
