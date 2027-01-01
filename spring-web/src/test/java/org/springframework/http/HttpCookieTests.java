/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link HttpCookie}.
 *
 * @author Juyeon Choi
 */
class HttpCookieTests {

	@Test
	void equalsWithSameName() {
		HttpCookie cookie1 = new HttpCookie("a", "1");
		HttpCookie cookie2 = new HttpCookie("a", "1");

		assertThat(cookie1).isEqualTo(cookie2);
		assertThat(cookie1).hasSameHashCodeAs(cookie2);
	}

	@Test
	void equalsIsCaseSensitiveForName() {
		HttpCookie cookie1 = new HttpCookie("A", "1");
		HttpCookie cookie2 = new HttpCookie("a", "1");

		assertThat(cookie1).isNotEqualTo(cookie2);
	}

}
