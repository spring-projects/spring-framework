/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.net.URI;

import org.jspecify.annotations.Nullable;

/**
 * Reusable definition of an RFC 9457 problem type, made of a type URI, a
 * status code, and an optional title.
 *
 * <p>While {@link ProblemDetail} represents a single occurrence of a problem,
 * a {@code ProblemType} describes the problem itself, so that it can be shared
 * across controllers, exception handlers, tests, and API documentation.
 * Typically implemented by an enum, for example,
 * {@code enum OrderProblem implements ProblemType}.
 *
 * @author Sukhrob Tokhirov
 * @since 7.2
 * @see ProblemDetail
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc9457#section-3.1.1">RFC 9457, Section 3.1.1</a>
 */
public interface ProblemType {

	/**
	 * Return the URI that identifies the problem type.
	 */
	URI getType();

	/**
	 * Return the HTTP status code for occurences of this problem type.
	 */
	HttpStatusCode getStatusCode();

	/**
	 * Return the a short, human-readable summary of the problem type, or
	 * {@code null} to fall back on the reason phrase of the status code.
	 * @see ProblemType#getTitle()
	 */
	@Nullable String getTitle();
}
