/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.util;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link ForwardedHeaderUtils}.
 *
 * @author Rossen Stoyanchev
 */
class ForwardedHeaderUtilsTests {

	@Test
	void fromHttpRequest() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/path");
		request.setQueryString("a=1");

		ServletServerHttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());
		assertThat(result.getScheme()).isEqualTo("http");
		assertThat(result.getHost()).isEqualTo("localhost");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
		assertThat(result.getQuery()).isEqualTo("a=1");
	}

	@ParameterizedTest // gh-17368, gh-27097
	@ValueSource(strings = {"https", "wss"})
	void fromHttpRequestResetsPort443(String protocol) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("X-Forwarded-Proto", protocol);
		request.addHeader("X-Forwarded-Host", "84.198.58.199");
		request.addHeader("X-Forwarded-Port", 443);
		request.setScheme("http");
		request.setServerName("example.com");
		request.setServerPort(80);
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo(protocol);
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
	}

	@ParameterizedTest // gh-27097
	@ValueSource(strings = {"http", "ws"})
	void fromHttpRequestResetsPort80(String protocol) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("X-Forwarded-Proto", protocol);
		request.addHeader("X-Forwarded-Host", "84.198.58.199");
		request.addHeader("X-Forwarded-Port", 80);
		request.setScheme("http");
		request.setServerName("example.com");
		request.setServerPort(80);
		request.setRequestURI("/path");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo(protocol);
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
	}

	@Test  // SPR-14761
	void fromHttpRequestWithForwardedIPv4Host() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("https");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("Forwarded", "host=192.168.0.1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("https://192.168.0.1/mvc-showcase");
	}

	@Test  // SPR-14761
	void fromHttpRequestWithForwardedIPv6() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("Forwarded", "host=[1abc:2abc:3abc::5ABC:6abc]");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("http://[1abc:2abc:3abc::5ABC:6abc]/mvc-showcase");
	}

	@Test  // SPR-14761
	void fromHttpRequestWithForwardedIPv6Host() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "[1abc:2abc:3abc::5ABC:6abc]");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("http://[1abc:2abc:3abc::5ABC:6abc]/mvc-showcase");
	}

	@Test  // SPR-14761
	void fromHttpRequestWithForwardedIPv6HostAndPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "[1abc:2abc:3abc::5ABC:6abc]:8080");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("http://[1abc:2abc:3abc::5ABC:6abc]:8080/mvc-showcase");
	}

	@Test  // gh-26748
	void fromHttpRequestWithForwardedInvalidIPv6Address() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "2a02:918:175:ab60:45ee:c12c:dac1:808b");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);

		assertThatThrownBy(() -> adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void fromHttpRequestWithForwardedHost() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("https");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "anotherHost");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("https://anotherHost/mvc-showcase");
	}

	@Test  // SPR-10701
	void fromHttpRequestWithForwardedHostIncludingPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "webtest.foo.bar.com:443");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getHost()).isEqualTo("webtest.foo.bar.com");
		assertThat(result.getPort()).isEqualTo(443);
	}

	@Test  // SPR-11140
	void fromHttpRequestWithForwardedHostMultiValuedHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(-1);
		request.addHeader("X-Forwarded-Host", "a.example.org, b.example.org, c.example.org");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getHost()).isEqualTo("a.example.org");
		assertThat(result.getPort()).isEqualTo(-1);
	}

	@Test  // SPR-11855
	void fromHttpRequestWithForwardedHostAndPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(8080);
		request.addHeader("X-Forwarded-Host", "foobarhost");
		request.addHeader("X-Forwarded-Port", "9090");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getHost()).isEqualTo("foobarhost");
		assertThat(result.getPort()).isEqualTo(9090);
	}

	@Test  // SPR-11872
	void fromHttpRequestWithForwardedHostWithDefaultPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(10080);
		request.addHeader("X-Forwarded-Host", "example.org");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getHost()).isEqualTo("example.org");
		assertThat(result.getPort()).isEqualTo(-1);
	}

	@Test  // SPR-16262
	void fromHttpRequestWithForwardedProtoWithDefaultPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("example.org");
		request.setServerPort(10080);
		request.addHeader("X-Forwarded-Proto", "https");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("example.org");
		assertThat(result.getPort()).isEqualTo(-1);
	}

	@Test  // SPR-16863
	void fromHttpRequestWithForwardedSsl() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("example.org");
		request.setServerPort(10080);
		request.addHeader("X-Forwarded-Ssl", "on");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("example.org");
		assertThat(result.getPort()).isEqualTo(-1);
	}

	@Test
	void fromHttpRequestWithForwardedHostWithForwardedScheme() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(10080);
		request.addHeader("X-Forwarded-Host", "example.org");
		request.addHeader("X-Forwarded-Proto", "https");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getHost()).isEqualTo("example.org");
		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getPort()).isEqualTo(-1);
	}

	@Test  // SPR-12771
	void fromHttpRequestWithForwardedProtoAndDefaultPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(80);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Proto", "https");
		request.addHeader("X-Forwarded-Host", "84.198.58.199");
		request.addHeader("X-Forwarded-Port", "443");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("https://84.198.58.199/mvc-showcase");
	}

	@Test  // SPR-12813
	void fromHttpRequestWithForwardedPortMultiValueHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(9090);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "a.example.org");
		request.addHeader("X-Forwarded-Port", "80,52022");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("http://a.example.org/mvc-showcase");
	}

	@Test  // SPR-12816
	void fromHttpRequestWithForwardedProtoMultiValueHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setScheme("http");
		request.setServerName("localhost");
		request.setServerPort(8080);
		request.setRequestURI("/mvc-showcase");
		request.addHeader("X-Forwarded-Host", "a.example.org");
		request.addHeader("X-Forwarded-Port", "443");
		request.addHeader("X-Forwarded-Proto", "https,https");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromXForwardedHeaders(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.toString()).isEqualTo("https://a.example.org/mvc-showcase");
	}

	@Test  // gh-19890
	void fromHttpRequestWithEmptyScheme() {
		HttpRequest request = new HttpRequest() {
			@Override
			public HttpMethod getMethod() {
				return HttpMethod.GET;
			}

			@Override
			public URI getURI() {
				return UriComponentsBuilder.fromUriString("/").build().toUri();
			}

			@Override
			public Map<String, Object> getAttributes() {
				return Collections.emptyMap();
			}

			@Override
			public HttpHeaders getHeaders() {
				return new HttpHeaders();
			}
		};
		UriComponents result = adaptFromXForwardedHeaders(request.getURI(), request.getHeaders());

		assertThat(result.toString()).isEqualTo("/");
	}

	@Test  // SPR-11856
	void fromHttpRequestForwardedHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=https; host=84.198.58.199");
		request.setScheme("http");
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestForwardedHeaderQuoted() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=\"https\"; host=\"84.198.58.199\"");
		request.setScheme("http");
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestMultipleForwardedHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "host=84.198.58.199;proto=https");
		request.addHeader("Forwarded", "proto=ftp; host=1.2.3.4");
		request.setScheme("http");
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestMultipleForwardedHeaderComma() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "host=84.198.58.199 ;proto=https, proto=ftp; host=1.2.3.4");
		request.setScheme("http");
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestForwardedHeaderWithHostPortAndWithoutServerPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=https; host=84.198.58.199:9090");
		request.setScheme("http");
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
		assertThat(result.getPort()).isEqualTo(9090);
		assertThat(result.toUriString()).isEqualTo("https://84.198.58.199:9090/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestForwardedHeaderWithHostPortAndServerPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=https; host=84.198.58.199:9090");
		request.setScheme("http");
		request.setServerPort(8080);
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
		assertThat(result.getPort()).isEqualTo(9090);
		assertThat(result.toUriString()).isEqualTo("https://84.198.58.199:9090/rest/mobile/users/1");
	}

	@Test
	void fromHttpRequestForwardedHeaderWithoutHostPortAndWithServerPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=https; host=84.198.58.199");
		request.setScheme("http");
		request.setServerPort(8080);
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("84.198.58.199");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.toUriString()).isEqualTo("https://84.198.58.199/rest/mobile/users/1");
	}

	@Test  // SPR-16262
	void fromHttpRequestForwardedHeaderWithProtoAndServerPort() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "proto=https");
		request.setScheme("http");
		request.setServerPort(8080);
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("example.com");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.toUriString()).isEqualTo("https://example.com/rest/mobile/users/1");
	}

	@Test  // gh-25737
	void fromHttpRequestForwardedHeaderComma() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", "for=192.0.2.0,for=192.0.2.1;proto=https;host=192.0.2.3:9090");
		request.setScheme("http");
		request.setServerPort(8080);
		request.setServerName("example.com");
		request.setRequestURI("/rest/mobile/users/1");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getHostString()).isEqualTo("192.0.2.0");

		UriComponents result = info.uriComponentsBuilder().build();
		assertThat(result.getScheme()).isEqualTo("http");
		assertThat(result.getHost()).isEqualTo("example.com");
		assertThat(result.getPath()).isEqualTo("/rest/mobile/users/1");
		assertThat(result.getPort()).isEqualTo(8080);
	}

	@Test  // gh-34253
	void fromHttpRequestXForwardedHeaderForIpv6Formatting() {
		HttpHeaders headers = new HttpHeaders();
		headers.add("X-Forwarded-For", "fd00:fefe:1::4, 192.168.0.1");

		InetSocketAddress address = ForwardedHeaderUtils.parseXForwardedHeaders(
				URI.create("https://example.com"), headers).forAddress();

		assertThat(address.getHostName()).isEqualTo("[fd00:fefe:1::4]");
	}

	@Test
	void parseForwardedByHeader() {
		HttpHeaders headers = new HttpHeaders();
		headers.add("Forwarded", "by=[fd00:fefe:1::4], 192.168.0.1");

		InetSocketAddress address = ForwardedHeaderUtils.parseStandardHeader(
				URI.create("https://example.com"), headers).byAddress();

		assertThat(address.getHostName()).isEqualTo("[fd00:fefe:1::4]");
	}

	@Test  // gh-37114
	void parseForwardedForAndByWithoutPort() {
		HttpHeaders headers = new HttpHeaders();
		headers.add("Forwarded", "for=192.0.2.0;by=203.0.113.43");

		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(URI.create("https://example.com"), headers);

		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getHostString()).isEqualTo("192.0.2.0");
		assertThat(info.forAddress().getPort()).isEqualTo(0);
		assertThat(info.byAddress()).isNotNull();
		assertThat(info.byAddress().getHostString()).isEqualTo("203.0.113.43");
		assertThat(info.byAddress().getPort()).isEqualTo(0);
	}

	@Test  // gh-37114
	void parseForwardedForAndByWithPort() {
		HttpHeaders headers = new HttpHeaders();
		headers.add("Forwarded", "for=\"192.0.2.0:4711\";by=\"[2001:db8:cafe::17]:4712\"");

		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(URI.create("https://example.com"), headers);

		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getPort()).isEqualTo(4711);
		assertThat(info.byAddress()).isNotNull();
		assertThat(info.byAddress().getPort()).isEqualTo(4712);
	}

	@Test  // gh-37114
	void parseXForwardedForWithoutPort() {
		HttpHeaders headers = new HttpHeaders();
		headers.add("X-Forwarded-For", "192.0.2.0");

		InetSocketAddress address = ForwardedHeaderUtils.parseXForwardedHeaders(
				URI.create("https://example.com"), headers).forAddress();

		assertThat(address).isNotNull();
		assertThat(address.getHostString()).isEqualTo("192.0.2.0");
		assertThat(address.getPort()).isEqualTo(0);
	}

	@Test  // gh-37114
	@SuppressWarnings("removal")
	void parseWithDeprecatedMethodsUsesFallbackPort() {
		URI uri = URI.create("https://example.com");
		InetSocketAddress remoteAddress = new InetSocketAddress("example.client", 47011);
		InetSocketAddress localAddress = new InetSocketAddress("example.server", 47012);

		HttpHeaders headers = new HttpHeaders();
		headers.add("Forwarded", "for=192.0.2.0;by=203.0.113.43");

		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(uri, headers, remoteAddress, localAddress);

		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getPort()).isEqualTo(47011);
		assertThat(info.byAddress()).isNotNull();
		assertThat(info.byAddress().getPort()).isEqualTo(47012);

		info = ForwardedHeaderUtils.parseStandardHeader(uri, headers, null, null);
		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getPort()).isEqualTo(443);

		headers = new HttpHeaders();
		headers.add("X-Forwarded-For", "192.0.2.0");

		info = ForwardedHeaderUtils.parseXForwardedHeaders(uri, headers, remoteAddress, null);
		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getPort()).isEqualTo(47011);
	}

	@Test
	@SuppressWarnings("removal")
	void adaptFromForwardedHeadersWithInvalidPort() {
		URI uri = URI.create("https://example.com");
		HttpHeaders headers = new HttpHeaders();
		headers.add("X-Forwarded-Port", "invalid");
		headers.add("Authorization", "Bearer secret");

		assertThatThrownBy(() -> ForwardedHeaderUtils.adaptFromForwardedHeaders(uri, headers))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("X-Forwarded-Port: invalid")
				.hasMessageNotContaining("Authorization")
				.hasMessageNotContaining("secret");
	}

	@Test
	void parseForwardedHeaderIgnoresEmptyValues() {
		MockHttpServletRequest request = createRequest("for=\"\";by=;proto=https;host=");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(info.forAddress()).isNull();
		assertThat(info.byAddress()).isNull();
		UriComponents result = info.uriComponentsBuilder().build();
		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("example.com");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
	}

	@Test
	void parseForwardedHeaderIgnoresEmptyProto() {
		MockHttpServletRequest request = createRequest("proto=;host=a.example.org");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		UriComponents result = adaptFromForwardedHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(result.getScheme()).isEqualTo("http");
		assertThat(result.getHost()).isEqualTo("a.example.org");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
	}

	@Test
	void parseForwardedHeaderSkipsLeadingEmptyElements() {
		MockHttpServletRequest request =
				createRequest(", ,for=192.0.2.60;proto=https;host=a.example.org, for=192.0.2.61");

		HttpRequest httpRequest = new ServletServerHttpRequest(request);
		ForwardedHeaderUtils.ForwardedInfo info =
				ForwardedHeaderUtils.parseStandardHeader(httpRequest.getURI(), httpRequest.getHeaders());

		assertThat(info.forAddress()).isNotNull();
		assertThat(info.forAddress().getHostString()).isEqualTo("192.0.2.60");
		UriComponents result = info.uriComponentsBuilder().build();
		assertThat(result.getScheme()).isEqualTo("https");
		assertThat(result.getHost()).isEqualTo("a.example.org");
		assertThat(result.getPort()).isEqualTo(-1);
		assertThat(result.getPath()).isEqualTo("/path");
	}

	private static MockHttpServletRequest createRequest(String forwardedHeader) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Forwarded", forwardedHeader);
		request.setScheme("http");
		request.setServerName("example.com");
		request.setServerPort(8080);
		request.setRequestURI("/path");
		return request;
	}


	private static UriComponents adaptFromForwardedHeader(URI uri, HttpHeaders headers) {
		return ForwardedHeaderUtils.parseStandardHeader(uri, headers)
				.uriComponentsBuilder().build();
	}

	private static UriComponents adaptFromXForwardedHeaders(URI uri, HttpHeaders headers) {
		return ForwardedHeaderUtils.parseXForwardedHeaders(uri, headers)
				.uriComponentsBuilder().build();
	}

}
