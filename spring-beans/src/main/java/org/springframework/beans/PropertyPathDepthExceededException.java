/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans;

import java.beans.PropertyChangeEvent;

/**
 * Exception thrown when the nesting depth of a property path exceeds the
 * configured maximum.
 *
 * <p>In contrast to other {@link InvalidPropertyPathException} variants, the
 * {@linkplain #getPropertyPath() property path} reported by this exception is
 * not the complete path but rather the leading part of the path, up to the
 * nesting depth at which the maximum was exceeded.
 *
 * @author Sam Brannen
 * @since 7.1.1
 * @see PropertyPath.Options#withMaxNestedPathDepth(int)
 * @see ConfigurablePropertyAccessor#setMaxNestedPathDepth(int)
 */
@SuppressWarnings("serial")
public class PropertyPathDepthExceededException extends InvalidPropertyPathException {

	private final int maxNestedPathDepth;


	/**
	 * Create a new {@code PropertyPathDepthExceededException}.
	 * @param propertyPath the leading part of the offending property path, up
	 * to the nesting depth at which the maximum was exceeded
	 * @param maxNestedPathDepth the maximum nesting depth that was exceeded
	 */
	public PropertyPathDepthExceededException(String propertyPath, int maxNestedPathDepth) {
		super(propertyPath, "nesting depth exceeds the maximum of " + maxNestedPathDepth);
		this.maxNestedPathDepth = maxNestedPathDepth;
	}

	/**
	 * Create a new {@code PropertyPathDepthExceededException} for a failed
	 * attempt to set a property value.
	 * <p>The {@linkplain #getPropertyName() property name} of the supplied
	 * event is the complete property path, whereas the
	 * {@linkplain #getPropertyPath() property path} reported by this exception
	 * is the leading part of the path reported by the supplied cause.
	 * @param propertyChangeEvent the event for the property
	 * @param cause the original parsing exception
	 */
	public PropertyPathDepthExceededException(
			PropertyChangeEvent propertyChangeEvent, PropertyPathDepthExceededException cause) {

		super(propertyChangeEvent, cause);
		this.maxNestedPathDepth = cause.maxNestedPathDepth;
	}


	/**
	 * Return the leading part of the offending property path, up to the
	 * nesting depth at which the maximum was exceeded.
	 * <p>In contrast to other {@link InvalidPropertyPathException} variants,
	 * this is not the complete property path.
	 */
	@Override
	public String getPropertyPath() {
		return super.getPropertyPath();
	}

	/**
	 * Return the maximum nesting depth that was exceeded.
	 */
	public int getMaxNestedPathDepth() {
		return this.maxNestedPathDepth;
	}

}
