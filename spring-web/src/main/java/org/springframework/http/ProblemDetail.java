/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.io.Serializable;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import org.springframework.util.Assert;
import org.springframework.util.ObjectUtils;

/**
 * Representation for an RFC 9457 problem detail. Includes spec-defined
 * properties, and a {@link #getProperties() properties} map for additional,
 * non-standard properties.
 *
 * <p>For an extended response, an application can add to the
 * {@link #getProperties() properties} map. When using the Jackson library, the
 * {@code properties} map is expanded as top level JSON properties through the
 * {@link org.springframework.http.converter.json.ProblemDetailJacksonMixin}.
 *
 * <p>For an extended response, an application can also create a subclass with
 * additional properties. Subclasses can use the protected copy constructor to
 * re-create an existing {@code ProblemDetail} instance as the subclass, for example,
 * from an {@code @ControllerAdvice} such as
 * {@link org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler} or
 * {@link org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler}.
 *
 * @author Rossen Stoyanchev
 * @author Juergen Hoeller
 * @since 6.0
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc9457">RFC 9457</a>
 * @see org.springframework.web.ErrorResponse
 * @see org.springframework.web.ErrorResponseException
 */
public class ProblemDetail implements Serializable {

	private static final long serialVersionUID = 3307761915842206538L;


	private @Nullable URI type;

	private @Nullable String title;

	private int status;

	private @Nullable String detail;

	private @Nullable URI instance;

	@SuppressWarnings("serial")
	private @Nullable Map<String, Object> properties;


	/**
	 * Protected constructor for subclasses.
	 * <p>To create a {@link ProblemDetail} instance, use static factory methods,
	 * {@link #forStatus(HttpStatusCode)} or {@link #forStatus(int)}.
	 * @param rawStatusCode the response status to use
	 */
	protected ProblemDetail(int rawStatusCode) {
		this.status = rawStatusCode;
	}

	/**
	 * Copy constructor that a subclass can use to re-create and extend a
	 * {@code ProblemDetail} with additional properties.
	 */
	protected ProblemDetail(ProblemDetail other) {
		this.type = other.type;
		this.title = other.title;
		this.status = other.status;
		this.detail = other.detail;
		this.instance = other.instance;
		this.properties = (other.properties != null ? new LinkedHashMap<>(other.properties) : null);
	}

	/**
	 * No-arg constructor, for deserialization.
	 */
	protected ProblemDetail() {
	}


	/**
	 * Setter for the {@link #getType() problem type}.
	 * <p>By default, this is not set. According to the spec, when not present,
	 * the type is assumed to be "about:blank"
	 * @param type the problem type
	 */
	public void setType(@Nullable URI type) {
		this.type = type;
	}

	/**
	 * Return the configured {@link #setType(URI) problem type}.
	 */
	public @Nullable URI getType() {
		return this.type;
	}

	/**
	 * Setter for the {@link #getTitle() problem title}.
	 * <p>By default, if not explicitly set and the status is well-known, this
	 * is sourced from the {@link HttpStatus#getReasonPhrase()}.
	 * @param title the problem title
	 */
	public void setTitle(@Nullable String title) {
		this.title = title;
	}

	/**
	 * Return the configured {@link #setTitle(String) problem title}.
	 */
	public @Nullable String getTitle() {
		if (this.title == null) {
			HttpStatus httpStatus = HttpStatus.resolve(this.status);
			if (httpStatus != null) {
				return httpStatus.getReasonPhrase();
			}
		}
		return this.title;
	}

	/**
	 * Setter for the {@link #getStatus() problem status}.
	 * @param httpStatus the problem status
	 */
	public void setStatus(HttpStatus httpStatus) {
		this.status = httpStatus.value();
	}

	/**
	 * Setter for the {@link #getStatus() problem status}.
	 * @param status the problem status
	 */
	public void setStatus(int status) {
		this.status = status;
	}

	/**
	 * Return the status associated with the problem, provided either to the
	 * constructor or configured via {@link #setStatus(int)}.
	 */
	public int getStatus() {
		return this.status;
	}

	/**
	 * Setter for the {@link #getDetail() problem detail}.
	 * <p>By default, this is not set.
	 * @param detail the problem detail
	 */
	public void setDetail(@Nullable String detail) {
		this.detail = detail;
	}

	/**
	 * Return the configured {@link #setDetail(String) problem detail}.
	 */
	public @Nullable String getDetail() {
		return this.detail;
	}

	/**
	 * Setter for the {@link #getInstance() problem instance}.
	 * <p>By default, when {@code ProblemDetail} is returned from an
	 * {@code @ExceptionHandler} method, this is initialized to the request path.
	 * @param instance the problem instance
	 */
	public void setInstance(@Nullable URI instance) {
		this.instance = instance;
	}

	/**
	 * Return the configured {@link #setInstance(URI) problem instance}.
	 */
	public @Nullable URI getInstance() {
		return this.instance;
	}

	/**
	 * Set a "dynamic" property to be added to a generic {@link #getProperties()
	 * properties map}.
	 * <p>When Jackson JSON is present on the classpath, any properties set here
	 * are rendered as top level key-value pairs in the output JSON. Otherwise,
	 * they are rendered as a {@code "properties"} sub-map.
	 * @param name the property name
	 * @param value the property value, possibly {@code null} if the intent is
	 * to include a property with its value set to "null"
	 * @see org.springframework.http.converter.json.ProblemDetailJacksonMixin
	 */
	public void setProperty(String name, @Nullable Object value) {
		this.properties = (this.properties != null ? this.properties : new LinkedHashMap<>());
		this.properties.put(name, value);
	}

	/**
	 * Set a "dynamic" property only if it is not already present in the
	 * {@link #getProperties() properties map}, or if it is mapped to {@code null}.
	 * <p>When Jackson JSON is present on the classpath, any properties set here
	 * are rendered as top level key-value pairs in the output JSON. Otherwise,
	 * they are rendered as a {@code "properties"} sub-map.
	 * @param name the property name
	 * @param value the property value, possibly {@code null} if the intent is
	 * to include a property with its value set to "null"
	 * @since 7.1
	 * @see #setProperty(String, Object)
	 */
	public void setPropertyIfAbsent(String name, @Nullable Object value) {
		this.properties = (this.properties != null ? this.properties : new LinkedHashMap<>());
		this.properties.putIfAbsent(name, value);
	}

	/**
	 * Setter for the {@link #getProperties() properties map}.
	 * <p>By default, this is not set.
	 * <p>When Jackson JSON is present on the classpath, any properties set here
	 * are rendered as top level key-value pairs in the output JSON. Otherwise,
	 * they are rendered as a {@code "properties"} sub-map.
	 * @param properties the properties map
	 * @since 6.0.14
	 */
	public void setProperties(@Nullable Map<String, Object> properties) {
		this.properties = properties;
	}

	/**
	 * Return a generic map of properties that are not known ahead of time,
	 * possibly {@code null} if no properties have been added. To add a property,
	 * use {@link #setProperty(String, Object)}.
	 * <p>When Jackson JSON is present on the classpath, the content of this map
	 * is unwrapped and rendered as top level key-value pairs in the output JSON.
	 * Otherwise, they are rendered as a {@code "properties"} sub-map.
	 * @see org.springframework.http.converter.json.ProblemDetailJacksonMixin
	 */
	public @Nullable Map<String, Object> getProperties() {
		return this.properties;
	}


	@Override
	public boolean equals(@Nullable Object other) {
		return (this == other || (other instanceof ProblemDetail that &&
				ObjectUtils.nullSafeEquals(getType(), that.getType()) &&
				ObjectUtils.nullSafeEquals(getTitle(), that.getTitle()) &&
				this.status == that.status &&
				ObjectUtils.nullSafeEquals(this.detail, that.detail) &&
				ObjectUtils.nullSafeEquals(this.instance, that.instance) &&
				ObjectUtils.nullSafeEquals(this.properties, that.properties)));
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.type, getTitle(), this.status, this.detail,
				this.instance, this.properties);
	}

	@Override
	public String toString() {
		return getClass().getSimpleName() + "[" + initToStringContent() + "]";
	}

	/**
	 * Return a String representation of the {@code ProblemDetail} fields.
	 * Subclasses can override this to append additional fields.
	 */
	protected String initToStringContent() {
		return "type='" + getType() + "'" +
				", title='" + getTitle() + "'" +
				", status=" + getStatus() +
				", detail='" + getDetail() + "'" +
				", instance='" + getInstance() + "'" +
				", properties='" + getProperties() + "'";
	}


	// Static factory methods

	/**
	 * Create a {@code ProblemDetail} instance with the given status code.
	 */
	public static ProblemDetail forStatus(HttpStatusCode status) {
		Assert.notNull(status, "HttpStatusCode is required");
		return forStatus(status.value());
	}

	/**
	 * Create a {@code ProblemDetail} instance with the given status value.
	 */
	public static ProblemDetail forStatus(int status) {
		return new ProblemDetail(status);
	}

	/**
	 * Create a {@code ProblemDetail} instance with the given status and detail.
	 */
	public static ProblemDetail forStatusAndDetail(HttpStatusCode status, @Nullable String detail) {
		Assert.notNull(status, "HttpStatusCode is required");
		ProblemDetail problemDetail = forStatus(status.value());
		problemDetail.setDetail(detail);
		return problemDetail;
	}

}
