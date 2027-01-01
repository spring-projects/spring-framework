/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.util.StringUtils;

/**
 * Represents an ETag for HTTP conditional requests.
 *
 * @author Rossen Stoyanchev
 * @since 5.3.38
 * @param tag the unquoted tag value
 * @param weak whether the entity tag is for weak or strong validation
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc7232">RFC 7232</a>
 */
public record ETag(String tag, boolean weak) {

	private static final Log logger = LogFactory.getLog(ETag.class);

	private static final ETag WILDCARD = new ETag("*", false);


	/**
	 * Whether this a wildcard tag matching to any entity tag value.
	 */
	public boolean isWildcard() {
		return ("*".equals(this.tag) && !this.weak);
	}

	/**
	 * Perform a strong or weak comparison to another {@link ETag}.
	 * @param other the ETag to compare to
	 * @param strong whether to perform strong or weak comparison
	 * @return whether there is a match or not
	 * @since 6.2
	 * @see <a href="https://datatracker.ietf.org/doc/html/rfc9110#section-8.8.3.2">RFC 9110, Section 8.8.3.2</a>
	 */
	public boolean compare(ETag other, boolean strong) {
		if (!StringUtils.hasLength(tag()) || !StringUtils.hasLength(other.tag())) {
			return false;
		}

		if (strong && (weak() || other.weak())) {
			return false;
		}

		return tag().equals(other.tag());
	}

	@Override
	public boolean equals(@Nullable Object other) {
		return (this == other ||
				(other instanceof ETag oet && this.tag.equals(oet.tag) && this.weak == oet.weak));
	}

	@Override
	public int hashCode() {
		int result = this.tag.hashCode();
		result = 31 * result + Boolean.hashCode(this.weak);
		return result;
	}

	@Override
	public String toString() {
		return formattedTag();
	}

	/**
	 * Return the fully formatted tag including "W/" prefix and quotes.
	 */
	public String formattedTag() {
		if (isWildcard()) {
			return "*";
		}
		return (this.weak ? "W/" : "") + "\"" + this.tag + "\"";
	}


	/**
	 * Create an {@link ETag} instance from a String representation.
	 * @param rawValue the formatted ETag value
	 * @return the created instance
	 * @since 6.2
	 */
	public static ETag create(String rawValue) {
		boolean weak = rawValue.startsWith("W/");
		if (weak) {
			rawValue = rawValue.substring(2);
		}
		if ("*".equals(rawValue)) {
			return WILDCARD;
		}
		if (rawValue.length() >= 2 && rawValue.startsWith("\"") && rawValue.endsWith("\"")) {
			rawValue = rawValue.substring(1, rawValue.length() - 1);
		}
		return new ETag(rawValue, weak);
	}

	/**
	 * Parse entity tags from an "If-Match" or "If-None-Match" header.
	 * @param source the source string to parse
	 * @return the parsed ETags
	 */
	public static List<ETag> parse(String source) {

		List<ETag> result = new ArrayList<>();
		State state = State.BEFORE_QUOTES;
		int startIndex = -1;
		boolean weak = false;

		for (int i = 0; i < source.length(); i++) {
			char c = source.charAt(i);

			if (state == State.IN_QUOTES) {
				if (c == '"') {
					String tag = source.substring(startIndex, i);
					if (StringUtils.hasText(tag)) {
						result.add(new ETag(tag, weak));
					}
					state = State.AFTER_QUOTES;
					startIndex = -1;
					weak = false;
				}
				continue;
			}

			if (Character.isWhitespace(c)) {
				continue;
			}

			if (c == ',') {
				state = State.BEFORE_QUOTES;
				continue;
			}

			if (state == State.BEFORE_QUOTES) {
				if (c == '*') {
					result.add(WILDCARD);
					state = State.AFTER_QUOTES;
					continue;
				}
				if (c == '"') {
					state = State.IN_QUOTES;
					startIndex = i + 1;
					continue;
				}
				if (c == 'W' && source.length() > i + 2) {
					if (source.charAt(i + 1) == '/' && source.charAt(i + 2) == '"') {
						state = State.IN_QUOTES;
						i = i + 2;
						startIndex = i + 1;
						weak = true;
						continue;
					}
				}
			}

			if (logger.isDebugEnabled()) {
				logger.debug("Unexpected char at index " + i);
			}
		}

		if (state != State.IN_QUOTES && logger.isDebugEnabled()) {
			logger.debug("Expected closing '\"'");
		}

		return result;
	}

	/**
	 * Add quotes around the ETag value if not present already.
	 * @param tag the ETag value
	 * @return the resulting, quoted value
	 * @since 6.2
	 */
	public static String quoteETagIfNecessary(String tag) {
		if (tag.startsWith("W/\"")) {
			if (tag.length() > 3 && tag.endsWith("\"")) {
				return tag;
			}
		}
		else if (tag.startsWith("\"")) {
			if (tag.length() > 1 && tag.endsWith("\"")) {
				return tag;
			}
		}
		return ("\"" + tag + "\"");
	}


	private enum State {

		BEFORE_QUOTES, IN_QUOTES, AFTER_QUOTES

	}

}
