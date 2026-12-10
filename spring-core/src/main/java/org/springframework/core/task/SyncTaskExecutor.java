/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.core.task;

import java.io.Serializable;

import org.jspecify.annotations.Nullable;

import org.springframework.util.Assert;
import org.springframework.util.ConcurrencyThrottleSupport;

/**
 * {@link TaskExecutor} implementation that executes each task <i>synchronously</i>
 * in the calling thread. This can be used for testing purposes but also for
 * bounded execution in a Virtual Threads setup, relying on concurrency throttling
 * as inherited from the base class: see {@link #setConcurrencyLimit} (as of 7.0).
 *
 * <p>Execution in the calling thread does have the advantage of participating
 * in its thread context, for example the thread context class loader or the
 * thread's current transaction association. That said, in many cases,
 * asynchronous execution will be preferable: choose an asynchronous
 * {@code TaskExecutor} instead for such scenarios.
 *
 * @author Juergen Hoeller
 * @since 2.0
 * @see SimpleAsyncTaskExecutor
 */
@SuppressWarnings("serial")
public class SyncTaskExecutor extends ConcurrencyThrottleSupport implements TaskExecutor, Serializable {

	/**
	 * Specify whether to reject tasks when the concurrency limit has been reached,
	 * throwing {@link TaskRejectedException} (which extends the common
	 * {@link java.util.concurrent.RejectedExecutionException})
	 * on any further execution attempts.
	 * <p>The default is {@code false}, blocking the caller until the submission can
	 * be accepted. Switch this to {@code true} for immediate rejection instead.
	 * Alternatively, you may configure a {@link #setConcurrencyAccessTimeout timeout}.
	 * <p>Note: Set either this flag or {@link #setConcurrencyAccessTimeout}, not both.
	 * Otherwise, the last call is going to override former calls with its setting.
	 * @since 7.0.3
	 * @see #setConcurrencyLimit
	 * @see #setConcurrencyAccessTimeout
	 */
	public void setRejectTasksWhenLimitReached(boolean rejectTasksWhenLimitReached) {
		setConcurrencyAccessTimeout(rejectTasksWhenLimitReached ? 0 : -1);
	}


	/**
	 * Execute the given {@code task} synchronously, through direct
	 * invocation of its {@link Runnable#run() run()} method.
	 * <p>This can be used with a {@link #setConcurrencyLimit concurrency limit},
	 * analogous to a concurrency-bounded {@link SimpleAsyncTaskExecutor} setup.
	 * Also, the provided task may apply a retry policy via
	 * {@link org.springframework.core.retry.support.RetryTask}.
	 * @throws RuntimeException if propagated from the given {@code Runnable}
	 * @see #setConcurrencyLimit
	 * @see #setRejectTasksWhenLimitReached
	 * @see org.springframework.core.retry.support.RetryTask#wrap(Runnable)
	 */
	@Override
	public void execute(Runnable task) {
		Assert.notNull(task, "Task must not be null");
		if (isThrottleActive()) {
			beforeAccess();
			try {
				task.run();
			}
			finally {
				afterAccess();
			}
		}
		else {
			task.run();
		}
	}

	/**
	 * Execute the given {@code task} synchronously, through direct
	 * invocation of its {@link TaskCallback#call() call()} method.
	 * <p>This can be used with a {@link #setConcurrencyLimit concurrency limit},
	 * analogous to a concurrency-bounded {@link SimpleAsyncTaskExecutor} setup.
	 * Also, the provided task may apply a retry policy via
	 * {@link org.springframework.core.retry.support.RetryTask}.
	 * @param <V> the returned value type, if any
	 * @param <E> the exception propagated, if any
	 * @throws E if propagated from the given {@code TaskCallback}
	 * @since 7.0
	 * @see #setConcurrencyLimit
	 * @see #setRejectTasksWhenLimitReached
	 * @see org.springframework.core.retry.support.RetryTask#RetryTask(TaskCallback)
	 */
	public <V extends @Nullable Object, E extends Exception> V execute(TaskCallback<V, E> task) throws E {
		Assert.notNull(task, "Task must not be null");
		if (isThrottleActive()) {
			beforeAccess();
			try {
				return task.call();
			}
			finally {
				afterAccess();
			}
		}
		else {
			return task.call();
		}
	}

	@Override
	protected void onAccessRejected(String msg) {
		throw new TaskRejectedException(msg);
	}

}
