/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.util;

import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * @author Arjen Poutsma
 * @author Juergen Hoeller
 * @author Med Belamachi
 */
class UriUtilsTests {

	private static final Charset CHARSET = StandardCharsets.UTF_8;


	@Test
	void encodeScheme() {
		assertThat(UriUtils.encodeScheme("foobar+-.", CHARSET)).as("Invalid encoded result").isEqualTo("foobar+-.");
		assertThat(UriUtils.encodeScheme("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
	}

	@Test
	void encodeUserInfo() {
		assertThat(UriUtils.encodeUserInfo("foobar:", CHARSET)).as("Invalid encoded result").isEqualTo("foobar:");
		assertThat(UriUtils.encodeUserInfo("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
	}

	@Test
	void encodeHost() {
		assertThat(UriUtils.encodeHost("foobar", CHARSET)).as("Invalid encoded result").isEqualTo("foobar");
		assertThat(UriUtils.encodeHost("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
	}

	@Test
	void encodePort() {
		assertThat(UriUtils.encodePort("80", CHARSET)).as("Invalid encoded result").isEqualTo("80");
	}

	@Test
	void encodePath() {
		assertThat(UriUtils.encodePath("/foo/bar", CHARSET)).as("Invalid encoded result").isEqualTo("/foo/bar");
		assertThat(UriUtils.encodePath("/foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("/foo%20bar");
		assertThat(UriUtils.encodePath("/Z\u00fcrich", CHARSET)).as("Invalid encoded result").isEqualTo("/Z%C3%BCrich");
	}

	@Test
	void encodePathSegment() {
		assertThat(UriUtils.encodePathSegment("foobar", CHARSET)).as("Invalid encoded result").isEqualTo("foobar");
		assertThat(UriUtils.encodePathSegment("/foo/bar", CHARSET)).as("Invalid encoded result").isEqualTo("%2Ffoo%2Fbar");
	}

	@Test
	void encodeQuery() {
		assertThat(UriUtils.encodeQuery("foobar", CHARSET)).as("Invalid encoded result").isEqualTo("foobar");
		assertThat(UriUtils.encodeQuery("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
		assertThat(UriUtils.encodeQuery("foobar/+", CHARSET)).as("Invalid encoded result").isEqualTo("foobar/+");
		assertThat(UriUtils.encodeQuery("T\u014dky\u014d", CHARSET)).as("Invalid encoded result").isEqualTo("T%C5%8Dky%C5%8D");
	}

	@Test
	void encodeQueryParam() {
		assertThat(UriUtils.encodeQueryParam("foobar", CHARSET)).as("Invalid encoded result").isEqualTo("foobar");
		assertThat(UriUtils.encodeQueryParam("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
		assertThat(UriUtils.encodeQueryParam("foo&bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%26bar");
	}

	@Test
	void encodeFragment() {
		assertThat(UriUtils.encodeFragment("foobar", CHARSET)).as("Invalid encoded result").isEqualTo("foobar");
		assertThat(UriUtils.encodeFragment("foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("foo%20bar");
		assertThat(UriUtils.encodeFragment("foobar/", CHARSET)).as("Invalid encoded result").isEqualTo("foobar/");
	}

	@Test
	void encode() {
		assertThat(UriUtils.encode("foo", CHARSET)).as("Invalid encoded result").isEqualTo("foo");
		assertThat(UriUtils.encode("https://example.com/foo bar", CHARSET)).as("Invalid encoded result").isEqualTo("https%3A%2F%2Fexample.com%2Ffoo%20bar");
	}

	@Test
	void decode() {
		assertThat(UriUtils.decode("", CHARSET)).as("Invalid encoded URI").isEmpty();
		assertThat(UriUtils.decode("foobar", CHARSET)).as("Invalid encoded URI").isEqualTo("foobar");
		assertThat(UriUtils.decode("foo%20bar", CHARSET)).as("Invalid encoded URI").isEqualTo("foo bar");
		assertThat(UriUtils.decode("foo%2bbar", CHARSET)).as("Invalid encoded URI").isEqualTo("foo+bar");
		assertThat(UriUtils.decode("T%C5%8Dky%C5%8D", CHARSET)).as("Invalid encoded result").isEqualTo("T\u014dky\u014d");
		assertThat(UriUtils.decode("/Z%C3%BCrich", CHARSET)).as("Invalid encoded result").isEqualTo("/Z\u00fcrich");
		assertThat(UriUtils.decode("T\u014dky\u014d", CHARSET)).as("Invalid encoded result").isEqualTo("T\u014dky\u014d");
		assertThat(UriUtils.decode("%20\u2019", CHARSET)).as("Invalid encoded result").isEqualTo(" \u2019");
		assertThat(UriUtils.decode("\u015bp\u0159\u00ec\u0144\u0121", CHARSET)).as("Invalid encoded result").isEqualTo("śpřìńġ");
		assertThat(UriUtils.decode("%20\u015bp\u0159\u00ec\u0144\u0121", CHARSET)).as("Invalid encoded result").isEqualTo(" śpřìńġ");
	}

	@Test
	void decodeInvalidSequence() {
		assertThatIllegalArgumentException().isThrownBy(() ->
				UriUtils.decode("foo%2", CHARSET));
		assertThatIllegalArgumentException().isThrownBy(() ->
				UriUtils.decode("foo%", CHARSET));
		assertThatIllegalArgumentException().isThrownBy(() ->
				UriUtils.decode("%", CHARSET));
		assertThatIllegalArgumentException().isThrownBy(() ->
				UriUtils.decode("%zz", CHARSET));
	}

	@Test
	void extractFileExtension() {
		assertThat(UriUtils.extractFileExtension("index.html")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/index.html")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html#/a")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html#/path/a")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html#/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html#aaa?bbb")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html#aaa.xml?bbb")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html?param=a")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html?param=/path/a")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html?param=/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html?param=/path/a#/path/a")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/view.html?param=/path/a.do#/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products;q=11/view.html?param=/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products;q=11/view.html;r=22?param=/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products;q=11/view.html;r=22;s=33?param=/path/a.do")).isEqualTo("html");
		assertThat(UriUtils.extractFileExtension("/products/.html")).isEqualTo("html");
	}

	@Test
	void formatUriStripsQuery() {
		URI uri = URI.create("https://api.example.com:8443/path?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://api.example.com:8443/path");
	}

	@Test
	void formatUriStripsUserInfo() {
		URI uri = URI.create("https://admin:secret@host/api?token=abc");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://host/api");
	}

	@Test
	void formatUriStripsFragment() {
		URI uri = URI.create("https://host/page?q=1#section");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://host/page");
	}

	@Test
	void formatUriRemainsPathEncodedWhenStrippingQuery() {
		URI uri = URI.create("https://host/hello%20world?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://host/hello%20world");
	}

	@Test
	void formatUriQuestionMarkInFragmentNotTreatedAsQuery() {
		URI uri = URI.create("https://host/page#frag?param=value");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://host/page");
	}

	@Test
	void formatUriIpv6Host() {
		URI uri = URI.create("http://[::1]:8080/path?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("http://[::1]:8080/path");
	}

	@Test
	void formatUriIpv6HostWithZoneId() {
		URI uri = URI.create("http://user@[fe80::1%25eth0]:8080/path?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("http://[fe80::1%25eth0]:8080/path");
	}

	@Test
	void formatUriRegistryBasedAuthorityStripsQuery() {
		URI uri = URI.create("ws://my_host:8080/ws?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("ws://my_host:8080/ws");
	}

	@Test
	void formatUriRegistryBasedAuthorityWithUserInfo() {
		URI uri = URI.create("ws://admin:secret@my_host:8080/ws");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("ws://my_host:8080/ws");
	}

	@Test
	void formatUriAuthorityWithMultipleAtSigns() {
		URI uri = URI.create("http://user:p@ss@host:8080/path");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("http://host:8080/path");
	}

	@Test
	void formatUriStripsUserInfoWithoutQuery() {
		URI uri = URI.create("https://admin:secret@host:8443/api");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("https://host:8443/api");
	}

	@Test
	void formatUriOpaqueUri() {
		URI uri = URI.create("mailto:user@example.com?subject=hello");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("mailto:user@example.com?subject=hello");
	}

	@Test
	void formatUriOpaqueUriStripsFragment() {
		URI uri = URI.create("mailto:user@example.com#section");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("mailto:user@example.com");
	}

	@Test
	void formatUriRelativeUri() {
		URI uri = URI.create("/api/search?q=1");
		assertThat(UriUtils.formatUri(uri)).isEqualTo("/api/search");
	}

}
