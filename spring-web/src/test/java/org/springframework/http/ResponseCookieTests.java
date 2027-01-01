/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link ResponseCookie}.
 *
 * @author Rossen Stoyanchev
 */
class ResponseCookieTests {

	@Test
	void basic() {

		assertThat(ResponseCookie.from("id", null).build().toString()).isEqualTo("id=");
		assertThat(ResponseCookie.from("id", "1fWa").build().toString()).isEqualTo("id=1fWa");

		ResponseCookie cookie = ResponseCookie.from("id", "1fWa")
				.domain("abc").path("/path").maxAge(0).httpOnly(true).partitioned(true).secure(true).sameSite("None")
				.build();

		assertThat(cookie.toString()).isEqualTo("id=1fWa; Path=/path; Domain=abc; " +
				"Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; " +
				"Secure; HttpOnly; Partitioned; SameSite=None");
	}

	@Test
	void nameChecks() {

		Arrays.asList("id", "i.d.", "i-d", "+id", "i*d", "i$d", "#id")
				.forEach(name -> ResponseCookie.from(name, "value").build());

		Arrays.asList("\"id\"", "id\t", "i\td", "i d", "i;d", "{id}", "[id]", "\"", "id\u0091")
				.forEach(name -> assertThatThrownBy(() -> ResponseCookie.from(name, "value").build())
						.hasMessageContaining("RFC2616 token"));
	}

	@Test
	void valueChecks() {

		Arrays.asList("1fWa", "", null, "1f=Wa", "1f-Wa", "1f/Wa", "1.f.W.a.")
				.forEach(value -> ResponseCookie.from("id", value).build());

		Arrays.asList("1f\tWa", "\t", "1f Wa", "1f;Wa", "\"1fWa", "1f\\Wa", "1f\"Wa", "\"", "1fWa\u0005", "1f\u0091Wa")
				.forEach(value -> assertThatThrownBy(() -> ResponseCookie.from("id", value).build())
						.hasMessageContaining("RFC2616 cookie value"));
	}

	@Test
	void domainChecks() {

		Arrays.asList("abc", "abc.org", "abc-def.org", "abc3.org", ".abc.org")
				.forEach(domain -> ResponseCookie.from("n", "v").domain(domain).build());

		Arrays.asList("-abc.org", "abc.org.", "abc.org-")
				.forEach(domain -> assertThatThrownBy(() -> ResponseCookie.from("n", "v").domain(domain).build())
						.hasMessageContaining("Invalid first/last char"));

		Arrays.asList("abc..org", "abc.-org", "abc-.org")
				.forEach(domain -> assertThatThrownBy(() -> ResponseCookie.from("n", "v").domain(domain).build())
						.hasMessageContaining("invalid cookie domain char"));
	}

	@Test
	void sameSiteChecks() {

		Arrays.asList("Strict", "Lax", "None")
				.forEach(sameSite -> ResponseCookie.from("n", "v").sameSite(sameSite).build());

		Arrays.asList("Lax\r\nSet-Cookie: x=y", "Lax\n", "La;x", "Lax\t", "Lax\u0005")
				.forEach(sameSite -> assertThatThrownBy(() -> ResponseCookie.from("n", "v").sameSite(sameSite).build())
						.hasMessageContaining("Invalid cookie SameSite char"));
	}

	@Test
	void equalsWithSameNameDomainAndPath() {
		ResponseCookie cookie1 = ResponseCookie.from("a", "1").domain("abc.org").path("/").build();
		ResponseCookie cookie2 = ResponseCookie.from("a", "1").domain("abc.org").path("/").build();

		assertThat(cookie1).isEqualTo(cookie2);
		assertThat(cookie1).hasSameHashCodeAs(cookie2);
	}

	@Test
	void equalsIsCaseSensitiveForName() {
		ResponseCookie cookie1 = ResponseCookie.from("A", "1").domain("abc.org").path("/").build();
		ResponseCookie cookie2 = ResponseCookie.from("a", "1").domain("abc.org").path("/").build();

		assertThat(cookie1).isNotEqualTo(cookie2);
	}

	@Test // gh-24663
	void domainWithEmptyDoubleQuotes() {

		Arrays.asList("\"\"", "\t\"\" ", " \" \t \"\t")
				.forEach(domain -> {
					ResponseCookie cookie = ResponseCookie.fromClientResponse("id", "1fWa").domain(domain).build();
					assertThat(cookie.getDomain()).isNull();
				});

	}
}
