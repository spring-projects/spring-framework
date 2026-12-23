/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.test.web.support;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.spi.json.JacksonJsonProvider;
import com.jayway.jsonpath.spi.mapper.JacksonMappingProvider;
import org.junit.jupiter.api.Test;

import org.springframework.core.ParameterizedTypeReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link AbstractJsonPathAssertions}.
 *
 * @author Sébastien Deleuze
 */
class JsonPathAssertionsTests {

	private final TestJsonPathAssertions assertions =
			new TestJsonPathAssertions("{\"name\": null}", "$.name");


	@Test
	void valueWithNull() {
		assertions.value(value -> assertThat(value).isNull());
	}

	@Test
	void valueWithTargetTypeAndNull() {
		assertions.value(String.class, value -> assertThat(value).isNull());
	}

	@Test
	void valueWithParameterizedTypeAndNull() {
		assertions.value(new ParameterizedTypeReference<String>() {},
				value -> assertThat(value).isNull());
	}


	private static class TestJsonPathAssertions extends AbstractJsonPathAssertions<Object> {

		TestJsonPathAssertions(String content, String expression) {
			super("", content, expression, Configuration.builder()
					.jsonProvider(new JacksonJsonProvider())
					.mappingProvider(new JacksonMappingProvider())
					.build());
		}
	}

}
