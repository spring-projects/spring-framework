/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.resilience.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.aot.hint.annotation.Reflective;
import org.springframework.core.annotation.AliasFor;

/**
 * A common annotation specifying a concurrency limit for an individual method,
 * or for all proxy-invoked methods in a given class hierarchy if annotated at
 * the type level. The default behavior is to block further method invocations
 * when the limit has been reached. Alternatively, further invocations can be
 * rejected through configuring {@link #policy()} as {@code policy = REJECT}.
 *
 * <p>In the type-level case, all methods inheriting the concurrency limit
 * from the type level share a common concurrency throttle, with any mix
 * of such method invocations contributing to the shared concurrency limit.
 * Whereas for a locally annotated method, a local throttle with the specified
 * limit is going to be applied to invocations of that particular method only.
 *
 * <p>This is particularly useful with Virtual Threads where there is generally
 * no thread pool limit in place. For asynchronous tasks, this can be constrained
 * on {@link org.springframework.core.task.SimpleAsyncTaskExecutor}. For
 * synchronous invocations, this annotation provides equivalent behavior through
 * {@link org.springframework.aop.interceptor.ConcurrencyThrottleInterceptor}.
 * Alternatively, consider {@link org.springframework.core.task.SyncTaskExecutor}
 * and its inherited concurrency throttling support (new as of 7.0) for
 * programmatic use.
 *
 * @author Juergen Hoeller
 * @author Hyunsang Han
 * @author Sam Brannen
 * @since 7.0
 * @see EnableResilientMethods
 * @see ConcurrencyLimitBeanPostProcessor
 * @see org.springframework.aop.interceptor.ConcurrencyThrottleInterceptor
 * @see org.springframework.core.task.SyncTaskExecutor#setConcurrencyLimit
 * @see org.springframework.core.task.SimpleAsyncTaskExecutor#setConcurrencyLimit
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Reflective
public @interface ConcurrencyLimit {

	/**
	 * Alias for {@link #limit()}.
	 * <p>Intended to be used when no other attributes are needed &mdash; for
	 * example, {@code @ConcurrencyLimit(5)}.
	 * @see #limitString()
	 */
	@AliasFor("limit")
	int value() default Integer.MIN_VALUE;

	/**
	 * The concurrency limit.
	 * <p>Specify {@code 1} to effectively lock the target instance for each method
	 * invocation.
	 * <p>Specify a limit greater than {@code 1} for pool-like throttling, constraining
	 * the number of concurrent invocations similar to the upper bound of a pool.
	 * <p>Specify {@code -1} for unbounded concurrency.
	 * @see #value()
	 * @see #limitString()
	 * @see org.springframework.util.ConcurrencyThrottleSupport#UNBOUNDED_CONCURRENCY
	 */
	@AliasFor("value")
	int limit() default Integer.MIN_VALUE;

	/**
	 * The concurrency limit, as a configurable String.
	 * <p>A non-empty value specified here overrides the {@link #limit()} and
	 * {@link #value()} attributes.
	 * <p>This supports Spring-style "${...}" placeholders as well as SpEL expressions.
	 * <p>See the Javadoc for {@link #limit()} for details on supported values.
	 * @see #limit()
	 * @see org.springframework.util.ConcurrencyThrottleSupport#UNBOUNDED_CONCURRENCY
	 */
	String limitString() default "";

	/**
	 * A timeout for waiting for access once the concurrency limit has been reached.
	 * <p>The duration String can be in several formats:
	 * <ul>
	 * <li>a plain integer &mdash; which is interpreted to represent a duration in
	 * milliseconds by default</li>
	 * <li>any of the known {@link org.springframework.format.annotation.DurationFormat.Style
	 * DurationFormat.Style}: the {@link org.springframework.format.annotation.DurationFormat.Style#ISO8601 ISO8601}
	 * style or the {@link org.springframework.format.annotation.DurationFormat.Style#SIMPLE SIMPLE} style</li>
	 * <li>one of the above, with Spring-style "${...}" placeholders as well as SpEL expressions</li>
	 * </ul>
	 * <p>Note: This setting only applies in case of {@link ThrottlePolicy#BLOCK}.
	 * An empty String is equivalent to unbounded blocking (the default behavior).
	 * A value of 0 is effectively equivalent to {@link ThrottlePolicy#REJECT}.
	 * @since 7.1.1
	 * @see #policy()
	 */
	String accessTimeout() default "";

	/**
	 * The policy for throttling method invocations when the limit has been reached.
	 * <p>The default behavior is to block further concurrent invocations once the
	 * specified limit has been reached: {@link ThrottlePolicy#BLOCK}.
	 * <p>Switch this policy to {@code REJECT} for rejecting further invocations instead,
	 * throwing {@link org.springframework.resilience.InvocationRejectedException}
	 * (which extends the common {@link java.util.concurrent.RejectedExecutionException})
	 * on any further concurrent invocation attempts: {@link ThrottlePolicy#REJECT}.
	 * @since 7.0.3
	 * @see #accessTimeout()
	 */
	ThrottlePolicy policy() default ThrottlePolicy.BLOCK;


	/**
	 * Policy to apply for throttling method invocations when the limit has been reached.
	 * @since 7.0.3
	 */
	enum ThrottlePolicy {

		/**
		 * The default: block until we can invoke the method within the configured limit.
		 */
		BLOCK,

		/**
		 * Alternative: reject further method invocations once the limit has been reached.
		 * @see org.springframework.resilience.InvocationRejectedException
		 */
		REJECT
	}

}
