/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.util;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/**
 * Support class for throttling concurrent access to a specific resource.
 *
 * <p>Designed for use as a base class, with the subclass invoking
 * the {@link #beforeAccess()} and {@link #afterAccess()} methods at
 * appropriate points of its workflow. Note that {@code afterAccess}
 * should usually be called in a {@code finally} block!
 *
 * <p>The default concurrency limit of this support class is
 * {@link #UNBOUNDED_CONCURRENCY}. Subclasses may override this default;
 * check the javadoc of the concrete class that you're using.
 *
 * @author Juergen Hoeller
 * @since 1.2.5
 * @see #setConcurrencyLimit
 * @see #beforeAccess()
 * @see #afterAccess()
 * @see org.springframework.aop.interceptor.ConcurrencyThrottleInterceptor
 * @see java.io.Serializable
 */
@SuppressWarnings("serial")
public abstract class ConcurrencyThrottleSupport implements Serializable {

	/**
	 * Concurrency limit which signals unbounded concurrency: {@value}.
	 * <p>Setting the limit to this value permits unbounded concurrent access:
	 * that is, concurrency will not be throttled.
	 * @see #NO_CONCURRENCY
	 */
	public static final int UNBOUNDED_CONCURRENCY = -1;

	/**
	 * Concurrency limit which signals that concurrency throttling has been
	 * disabled: {@value}.
	 * <p>Setting the limit to this value prevents all access.
	 * @see #beforeAccess()
	 * @see #UNBOUNDED_CONCURRENCY
	 */
	public static final int NO_CONCURRENCY = 0;


	/** Transient to optimize serialization. */
	protected transient Log logger = LogFactory.getLog(getClass());

	private final Lock concurrencyLock = new ReentrantLock();

	private final Condition concurrencyCondition = this.concurrencyLock.newCondition();

	private long concurrencyAccessTimeout = -1;

	private int concurrencyLimit = UNBOUNDED_CONCURRENCY;

	private int concurrencyCount = 0;


	/**
	 * Specify a timeout (in milliseconds) for waiting for access once the
	 * concurrency limit has been reached.
	 * <p>The default is -1, indicating no timeout (blocking until interruption).
	 * Specify 0 to indicate immediate rejection instead, or a concrete timeout
	 * for bounded waiting.
	 * @since 7.1.1
	 * @see #setConcurrencyLimit
	 */
	public void setConcurrencyAccessTimeout(long concurrencyAccessTimeout) {
		this.concurrencyAccessTimeout = concurrencyAccessTimeout;
	}

	/**
	 * Set the maximum number of concurrent access attempts allowed.
	 * The default of {@value #UNBOUNDED_CONCURRENCY} indicates no concurrency
	 * limit at all.
	 * <p>In principle, this limit can be changed at runtime,
	 * although it is generally designed as a config time setting.
	 * <p>NOTE: Do not switch between {@code -1} and any concrete limit at runtime,
	 * as this will lead to inconsistent concurrency counts. A limit
	 * of {@code -1} effectively turns off concurrency counting completely.
	 * @see #setConcurrencyAccessTimeout
	 */
	public void setConcurrencyLimit(int concurrencyLimit) {
		this.concurrencyLimit = concurrencyLimit;
	}

	/**
	 * Return the maximum number of concurrent access attempts allowed.
	 * @see #setConcurrencyLimit
	 */
	public int getConcurrencyLimit() {
		return this.concurrencyLimit;
	}

	/**
	 * Return whether this throttle is currently active.
	 * @return {@code true} if the concurrency limit for this instance is active
	 * @see #getConcurrencyLimit()
	 */
	public boolean isThrottleActive() {
		return (this.concurrencyLimit >= 0);
	}


	/**
	 * To be invoked before the main execution logic of concrete subclasses.
	 * <p>This implementation applies the concurrency throttle.
	 * @see #onLimitReached()
	 * @see #afterAccess()
	 */
	protected void beforeAccess() {
		if (this.concurrencyLimit == NO_CONCURRENCY) {
			onAccessRejected("Concurrency limit set to NO_CONCURRENCY - not allowed to enter");
		}
		if (this.concurrencyLimit > 0) {
			this.concurrencyLock.lock();
			try {
				if (this.concurrencyCount >= this.concurrencyLimit) {
					onLimitReached();
				}
				if (logger.isDebugEnabled()) {
					logger.debug("Entering throttle at concurrency count " + this.concurrencyCount);
				}
				this.concurrencyCount++;
			}
			finally {
				this.concurrencyLock.unlock();
			}
		}
	}

	/**
	 * Triggered by {@link #beforeAccess()} when the concurrency limit has been reached.
	 * The default implementation blocks until the concurrency count allows for entering
	 * or possibly rejects the wait depending on the configured access timeout.
	 * @since 6.2.6
	 * @see #setConcurrencyAccessTimeout
	 * @see #onAccessRejected
	 */
	protected void onLimitReached() {
		long timeout = this.concurrencyAccessTimeout;
		if (timeout == 0) {
			onAccessRejected("Concurrency limit reached: " + getConcurrencyLimit());
		}
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
		boolean interrupted = false;
		while (this.concurrencyCount >= this.concurrencyLimit) {
			if (interrupted) {
				onAccessRejected("Thread was interrupted while waiting for access " +
						"but concurrency limit still does not allow for entering: " + getConcurrencyLimit());
			}
			if (logger.isDebugEnabled()) {
				logger.debug("Concurrency count " + this.concurrencyCount +
						" has reached limit " + this.concurrencyLimit + " - blocking");
			}
			try {
				if (timeout > 0) {
					long waitTime = deadline - System.nanoTime();
					if (this.concurrencyCondition.awaitNanos(waitTime) <= 0 &&
							this.concurrencyCount >= this.concurrencyLimit) {
						onAccessRejected("Timeout reached while waiting for access within concurrency limit: " +
								getConcurrencyLimit());
						timeout = -1;  // onAccessRejected did not throw - fall back to blocking
					}
				}
				else {
					this.concurrencyCondition.await();
				}
			}
			catch (InterruptedException ex) {
				// Re-interrupt current thread, to allow other threads to react.
				Thread.currentThread().interrupt();
				interrupted = true;
			}
		}
	}

	/**
	 * Triggered when access has been rejected due to the concurrency policy
	 * or due to interruption.
	 * <p>Implementations will typically throw a corresponding exception.
	 * When returning normally, regular access will still be attempted.
	 * <p>The default implementation throws an {@link IllegalStateException}.
	 * @param msg the rejection message (common exception messages are designed
	 * so that they can be appended with an identifier separated by a space
	 * in custom subclasses)
	 * @since 7.0.4
	 */
	protected void onAccessRejected(String msg) {
		throw new IllegalStateException(msg);
	}

	/**
	 * To be invoked after the main execution logic of concrete subclasses.
	 * @see #beforeAccess()
	 */
	protected void afterAccess() {
		if (this.concurrencyLimit >= 0) {
			boolean debug = logger.isDebugEnabled();
			this.concurrencyLock.lock();
			try {
				this.concurrencyCount--;
				if (debug) {
					logger.debug("Returning from throttle at concurrency count " + this.concurrencyCount);
				}
				this.concurrencyCondition.signal();
			}
			finally {
				this.concurrencyLock.unlock();
			}
		}
	}


	//---------------------------------------------------------------------
	// Serialization support
	//---------------------------------------------------------------------

	private void readObject(ObjectInputStream ois) throws IOException, ClassNotFoundException {
		// Rely on default serialization, just initialize state after deserialization.
		ois.defaultReadObject();

		// Initialize transient fields.
		this.logger = LogFactory.getLog(getClass());
	}

}
