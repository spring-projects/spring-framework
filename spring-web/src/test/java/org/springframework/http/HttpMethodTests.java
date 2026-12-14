/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * @author Arjen Poutsma
 */
class HttpMethodTests {

	@Test
	void comparison() {
		HttpMethod method1 = HttpMethod.valueOf("FOO");
		HttpMethod method2 = HttpMethod.valueOf("FOO");
		HttpMethod method3 = HttpMethod.valueOf("BAR");

		assertThat(method1).isEqualTo(method2);
		assertThat(method1).isNotEqualTo(method3);

		assertThat(method1.hashCode()).isEqualTo(method2.hashCode());

		assertThat(method1.compareTo(method2)).isEqualTo(0);
		assertThat(method1.compareTo(method3)).isNotEqualTo(0);
	}

	@Test
	void values() {
		HttpMethod[] values = HttpMethod.values();
		assertThat(values).containsExactly(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT,
				HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS, HttpMethod.TRACE, HttpMethod.QUERY);

		// check defensive copy
		values[0] = HttpMethod.POST;
		assertThat(HttpMethod.values()).containsExactly(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT,
				HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS, HttpMethod.TRACE, HttpMethod.QUERY);
	}

	@Test
	void valueOf() {
		HttpMethod get = HttpMethod.valueOf("GET");
		assertThat(get).isSameAs(HttpMethod.GET);

		get = HttpMethod.valueOf("Get");
		assertThat(get).isSameAs(HttpMethod.GET);

		get = HttpMethod.valueOf("get");
		assertThat(get).isSameAs(HttpMethod.GET);

		HttpMethod foo = HttpMethod.valueOf("foo");
		HttpMethod other = HttpMethod.valueOf("foo");
		assertThat(foo).isNotSameAs(other);
		assertThat(foo).isEqualTo(other);
	}

	@ParameterizedTest
	@ValueSource(strings = { "PROPFIND", "M-SEARCH", "foo.bar", "X_Y~1", "!#$%&'*+-.^_`|~" })
	void valueOfAcceptsTokens(String value) {
		assertThat(HttpMethod.valueOf(value).name()).isEqualTo(value);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "GE T", "FOO\n", "FOO\r", "FOO\t", "FO(O", "FOO/", "FO\"O" })
	void valueOfRejectsNonTokens(String value) {
		assertThatIllegalArgumentException().isThrownBy(() -> HttpMethod.valueOf(value))
				.withMessageContaining("Invalid HTTP method");
	}

	@Test
	void name() {
		HttpMethod method = HttpMethod.valueOf("FOO");
		assertThat(method.name()).isEqualTo("FOO");
	}

	@Test
	void matches() {
		assertThat(HttpMethod.GET.matches("GET")).isTrue();
		assertThat(HttpMethod.GET.matches("FOO")).isFalse();
	}

}
