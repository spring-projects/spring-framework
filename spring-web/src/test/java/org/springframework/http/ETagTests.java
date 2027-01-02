/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ETag}.
 */
class ETagTests {

	@Test
	void createWildcardIsWildcard() {
		ETag etag = ETag.create("*");
		assertThat(etag.isWildcard()).isTrue();
		assertThat(etag.formattedTag()).isEqualTo("*");
		assertThat(etag).isEqualTo(ETag.parse("*").get(0));
	}

	@Test
	void newWildcardTagIsWildcard() {
		ETag etag = new ETag("*", false);
		assertThat(etag.isWildcard()).isTrue();
		assertThat(etag.formattedTag()).isEqualTo("*");
	}

	@Test
	void createEmptyQuotedTag() {
		ETag etag = ETag.create("\"\"");
		assertThat(etag.tag()).isEmpty();
		assertThat(etag.formattedTag()).isEqualTo("\"\"");
	}

	@Test
	void createQuotedTag() {
		assertThat(ETag.create("\"a\"").tag()).isEqualTo("a");
		assertThat(ETag.create("W/\"a\"").weak()).isTrue();
	}

}
