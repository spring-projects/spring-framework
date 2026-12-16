/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.servlet.resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.resource.GzipSupport.GzippedFiles;
import org.springframework.web.testfixture.servlet.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link EncodedResourceResolver}.
 *
 * @author Jeremy Grelle
 * @author Rossen Stoyanchev
 */
@ExtendWith(GzipSupport.class)
class EncodedResourceResolverTests {

	private ResourceResolverChain resolver;

	private List<Resource> locations;

	@BeforeEach
	void setup() {
		Cache cache = new ConcurrentMapCache("resourceCache");

		VersionResourceResolver versionResolver = new VersionResourceResolver();
		versionResolver.setStrategyMap(Collections.singletonMap("/**", new ContentVersionStrategy()));

		List<ResourceResolver> resolvers = new ArrayList<>();
		resolvers.add(new CachingResourceResolver(cache));
		resolvers.add(new EncodedResourceResolver());
		resolvers.add(versionResolver);
		resolvers.add(new PathResourceResolver());
		this.resolver = new DefaultResourceResolverChain(resolvers);

		this.locations = new ArrayList<>();
		this.locations.add(new ClassPathResource("test/", getClass()));
		this.locations.add(new ClassPathResource("testalternatepath/", getClass()));
	}


	@Test
	void resolveGzipped(GzippedFiles gzippedFiles) {
		String file = "js/foo.js";
		gzippedFiles.create(file);
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "gzip");
		Resource actual = this.resolver.resolveResource(request, file, this.locations);

		assertThat(actual.getDescription()).isEqualTo(getResource(file + ".gz").getDescription());
		assertThat(actual.getFilename()).isEqualTo(getResource(file).getFilename());

		assertThat(actual).isInstanceOf(HttpResource.class);
		HttpHeaders headers = ((HttpResource) actual).getResponseHeaders();
		assertThat(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).isEqualTo("gzip");
		assertThat(headers.getFirst(HttpHeaders.VARY)).isEqualTo("Accept-Encoding");
	}

	@Test
	void resolveGzippedWithVersion(GzippedFiles gzippedFiles) {
		gzippedFiles.create("foo.css");
		String file = "foo-e36d2e05253c6c7085a91522ce43a0b4.css";
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "gzip");
		Resource resolved = this.resolver.resolveResource(request, file, this.locations);

		assertThat(resolved.getDescription()).isEqualTo(getResource("foo.css.gz").getDescription());
		assertThat(resolved.getFilename()).isEqualTo(getResource("foo.css").getFilename());
		assertThat(resolved).isInstanceOf(HttpResource.class);
	}

	@Test
	void resolveFromCacheWithEncodingVariants(GzippedFiles gzippedFiles) {
		// 1. Resolve, and cache .gz variant
		String file = "js/foo.js";
		gzippedFiles.create(file);
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/js/foo.js");
		request.addHeader("Accept-Encoding", "gzip");
		Resource resolved = this.resolver.resolveResource(request, file, this.locations);

		assertThat(resolved.getDescription()).isEqualTo(getResource(file + ".gz").getDescription());
		assertThat(resolved.getFilename()).isEqualTo(getResource(file).getFilename());
		assertThat(resolved).isInstanceOf(HttpResource.class);

		// 2. Resolve unencoded resource
		request = new MockHttpServletRequest("GET", "/js/foo.js");
		resolved = this.resolver.resolveResource(request, file, this.locations);

		assertThat(resolved.getDescription()).isEqualTo(getResource(file).getDescription());
		assertThat(resolved.getFilename()).isEqualTo(getResource(file).getFilename());
		assertThat(resolved).isNotInstanceOf(HttpResource.class);
	}

	@Test  // gh-37210
	void resolveWithServerPreferredCoding(@TempDir Path tempDir) throws IOException {
		Files.writeString(tempDir.resolve("foo.js"), "plain");
		Files.writeString(tempDir.resolve("foo.js.gz"), "gzip");
		Files.writeString(tempDir.resolve("foo.js.br"), "brotli");
		List<Resource> locations = List.of(new FileSystemResource(tempDir.toAbsolutePath() + "/"));
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "gzip, deflate, br, zstd");
		Resource actual = this.resolver.resolveResource(request, "foo.js", locations);

		assertThat(actual.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("brotli");
		assertThat(actual).isInstanceOf(HttpResource.class);
		HttpHeaders headers = ((HttpResource) actual).getResponseHeaders();
		assertThat(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).isEqualTo("br");
	}

	@Test
	void resolveUnencodedWhenGzipQualityIsZero(@TempDir Path tempDir) throws IOException {
		Files.writeString(tempDir.resolve("foo.js"), "plain");
		Files.writeString(tempDir.resolve("foo.js.gz"), "gzip");
		List<Resource> locations = List.of(new FileSystemResource(tempDir.toAbsolutePath() + "/"));

		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "gzip;q=0");
		Resource actual = this.resolver.resolveResource(request, "foo.js", locations);

		assertThat(actual.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("plain");
		assertThat(actual).isNotInstanceOf(HttpResource.class);

		request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "gzip");
		actual = this.resolver.resolveResource(request, "foo.js", locations);

		assertThat(actual.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("gzip");
		assertThat(actual).isInstanceOf(HttpResource.class);
	}

	@Test
	void resolveGzippedWhenBrotliQualityIsZero(@TempDir Path tempDir) throws IOException {
		Files.writeString(tempDir.resolve("foo.js"), "plain");
		Files.writeString(tempDir.resolve("foo.js.gz"), "gzip");
		Files.writeString(tempDir.resolve("foo.js.br"), "brotli");
		List<Resource> locations = List.of(new FileSystemResource(tempDir.toAbsolutePath() + "/"));
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Accept-Encoding", "br;q=0.000, gzip;q=1");
		Resource actual = this.resolver.resolveResource(request, "foo.js", locations);

		assertThat(actual.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("gzip");
		HttpHeaders headers = ((HttpResource) actual).getResponseHeaders();
		assertThat(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).isEqualTo("gzip");
	}

	@Test  // SPR-13149
	void resolveWithNullRequest() {
		String file = "js/foo.js";
		Resource resolved = this.resolver.resolveResource(null, file, this.locations);

		assertThat(resolved.getDescription()).isEqualTo(getResource(file).getDescription());
		assertThat(resolved.getFilename()).isEqualTo(getResource(file).getFilename());
	}

	private Resource getResource(String filePath) {
		return new ClassPathResource("test/" + filePath, getClass());
	}

}
