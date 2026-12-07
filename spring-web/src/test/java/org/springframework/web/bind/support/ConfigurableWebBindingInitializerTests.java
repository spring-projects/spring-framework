/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.bind.support;

import org.junit.jupiter.api.Test;

import org.springframework.beans.testfixture.beans.TestBean;
import org.springframework.web.bind.WebDataBinder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link ConfigurableWebBindingInitializer}.
 *
 * @author Sam Brannen
 * @since 7.1.1
 */
class ConfigurableWebBindingInitializerTests {

	private final ConfigurableWebBindingInitializer initializer = new ConfigurableWebBindingInitializer();

	private final WebDataBinder binder = new WebDataBinder(new TestBean());


	@Test  // gh-37845
	void defaultMaxNestedPathDepth() {
		assertThat(this.initializer.getMaxNestedPathDepth()).isEqualTo(WebDataBinder.DEFAULT_MAX_NESTED_PATH_DEPTH);

		this.initializer.initBinder(this.binder);

		assertThat(this.binder.getMaxNestedPathDepth()).isEqualTo(WebDataBinder.DEFAULT_MAX_NESTED_PATH_DEPTH);
	}

	@Test  // gh-37845
	void customMaxNestedPathDepth() {
		this.initializer.setMaxNestedPathDepth(42);
		assertThat(this.initializer.getMaxNestedPathDepth()).isEqualTo(42);

		this.initializer.initBinder(this.binder);

		assertThat(this.binder.getMaxNestedPathDepth()).isEqualTo(42);
	}

	@Test  // gh-37845
	void negativeMaxNestedPathDepthIsRejected() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> this.initializer.setMaxNestedPathDepth(-1))
				.withMessage("'maxNestedPathDepth' must not be negative");
	}

}
