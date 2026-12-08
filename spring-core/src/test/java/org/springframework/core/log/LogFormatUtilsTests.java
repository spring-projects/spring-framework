/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.core.log;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link LogFormatUtils}.
 *
 * @author Rossen Stoyanchev
 */
class LogFormatUtilsTests {

	@Test
	void formatValueWithNewlinesAndControlCharacters() {
		assertThat(LogFormatUtils.formatValue("a\nb\u0007c", -1, true)).isEqualTo("\"a<EOL>b?c\"");
		assertThat(LogFormatUtils.formatValue("a\nb\u0007c", -1, false)).isEqualTo("\"a\nb\u0007c\"");
	}

	@Test
	void formatValueWithLimitLength() {
		String value = "a".repeat(100) + "\n";
		assertThat(LogFormatUtils.formatValue(value, true)).isEqualTo("\"" + "a".repeat(100) + " (truncated)...\"");
		assertThat(LogFormatUtils.formatValue(value, false)).isEqualTo("\"" + value + "\"");
	}

	@Test
	void sanitizeValue() {
		assertThat(LogFormatUtils.sanitizeValue("a\nb\r\nc\u0007d")).isEqualTo("a<EOL>b<EOL><EOL>c?d");
		assertThat(LogFormatUtils.sanitizeValue("plain text")).isEqualTo("plain text");
		assertThat(LogFormatUtils.sanitizeValue("")).isEmpty();
	}

}
