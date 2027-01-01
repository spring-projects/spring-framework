/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;


/**
 * Tests for {@link CacheControl}.
 * @author Brian Clozel
 */
class CacheControlTests {

	@Test
	void emptyCacheControl() {
		CacheControl cc = CacheControl.empty();
		assertThat(cc.getHeaderValue()).isNull();
	}

	@Test
	void maxAge() {
		CacheControl cc = CacheControl.maxAge(1, TimeUnit.HOURS);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600");
	}

	@Test
	void maxAge_duration() {
		CacheControl cc = CacheControl.maxAge(Duration.ofHours(1));
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600");
	}

	@Test
	void maxAgeAndDirectives() {
		CacheControl cc = CacheControl.maxAge(3600, TimeUnit.SECONDS).cachePublic().noTransform();
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, no-transform, public");
	}

	@Test
	void maxAgeAndSMaxAge() {
		CacheControl cc = CacheControl.maxAge(1, TimeUnit.HOURS).sMaxAge(30, TimeUnit.MINUTES);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, s-maxage=1800");
	}

	@Test
	void maxAgeAndSMaxAge_duration() {
		CacheControl cc = CacheControl.maxAge(Duration.ofHours(1)).sMaxAge(Duration.ofMinutes(30));
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, s-maxage=1800");
	}

	@Test
	void noCachePrivate() {
		CacheControl cc = CacheControl.noCache().cachePrivate();
		assertThat(cc.getHeaderValue()).isEqualTo("no-cache, private");
	}

	@Test
	void noStore() {
		CacheControl cc = CacheControl.noStore();
		assertThat(cc.getHeaderValue()).isEqualTo("no-store");
	}

	@Test
	void mustUnderstand() {
		CacheControl cc = CacheControl.noStore().mustUnderstand();
		assertThat(cc.getHeaderValue()).isEqualTo("no-store, must-understand");
	}

	@Test
	void mustUnderstandWithoutNoStoreRejected() {
		assertThatIllegalStateException().isThrownBy(() -> CacheControl.maxAge(1, TimeUnit.HOURS).mustUnderstand());
	}

	@Test
	void cachePublicAndCachePrivateRejected() {
		assertThatIllegalStateException().isThrownBy(() -> CacheControl.empty().cachePrivate().cachePublic());
		assertThatIllegalStateException().isThrownBy(() -> CacheControl.empty().cachePublic().cachePrivate());
	}

	@Test
	void cachePublicWithNoStoreRejected() {
		assertThatIllegalStateException().isThrownBy(() -> CacheControl.noStore().cachePublic());
	}

	@Test
	void staleIfError() {
		CacheControl cc = CacheControl.maxAge(1, TimeUnit.HOURS).staleIfError(2, TimeUnit.HOURS);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, stale-if-error=7200");
	}

	@Test
	void staleIfError_duration() {
		CacheControl cc = CacheControl.maxAge(Duration.ofHours(1)).staleIfError(2, TimeUnit.HOURS);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, stale-if-error=7200");
	}

	@Test
	void staleWhileRevalidate() {
		CacheControl cc = CacheControl.maxAge(1, TimeUnit.HOURS).staleWhileRevalidate(2, TimeUnit.HOURS);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, stale-while-revalidate=7200");
	}

	@Test
	void staleWhileRevalidate_duration() {
		CacheControl cc = CacheControl.maxAge(Duration.ofHours(1)).staleWhileRevalidate(2, TimeUnit.HOURS);
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, stale-while-revalidate=7200");
	}

	@Test
	void negativeDurationsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> CacheControl.maxAge(Duration.ofSeconds(-5)));
		assertThatIllegalArgumentException().isThrownBy(() -> CacheControl.maxAge(-5, TimeUnit.SECONDS));
		assertThatIllegalArgumentException().isThrownBy(() -> CacheControl.empty().sMaxAge(Duration.ofSeconds(-1)));
		assertThatIllegalArgumentException().isThrownBy(() -> CacheControl.empty().staleWhileRevalidate(Duration.ofSeconds(-1)));
		assertThatIllegalArgumentException().isThrownBy(() -> CacheControl.empty().staleIfError(Duration.ofSeconds(-1)));
	}

	@Test
	void immutable() {
		CacheControl cc = CacheControl.maxAge(Duration.ofHours(1)).immutable();
		assertThat(cc.getHeaderValue()).isEqualTo("max-age=3600, immutable");
	}

}
