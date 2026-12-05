/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.servlet.mvc.method.annotation;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.core.log.LogMessage;
import org.springframework.scheduling.TaskScheduler;

/**
 * Sends a heartbeat event at a fixed rate to every registered {@link SseEmitter}
 * that has not emitted anything during the last period.
 *
 * @author Réda Housni Alaoui
 */
class SseEmitterHeartbeatExecutor {

	private static final Log logger = LogFactory.getLog(SseEmitterHeartbeatExecutor.class);

	private final TaskScheduler taskScheduler;
	private final Set<SseEmitter> emitters = ConcurrentHashMap.newKeySet();

	private final Object lifecycleMonitor = new Object();

	private final Duration period;

	@Nullable
	private volatile ScheduledFuture<?> taskFuture;

	public SseEmitterHeartbeatExecutor(TaskScheduler taskScheduler, Duration period) {
		this.taskScheduler = taskScheduler;
		this.period = period;
	}

	public void register(SseEmitter emitter) {
		startIfNeeded();

		Runnable closeCallback = () -> this.emitters.remove(emitter);
		emitter.onCompletion(closeCallback);
		emitter.onError(t -> closeCallback.run());
		emitter.onTimeout(closeCallback);

		this.emitters.add(emitter);
	}

	boolean isRegistered(SseEmitter emitter) {
		return this.emitters.contains(emitter);
	}

	private void startIfNeeded() {
		if (this.taskFuture != null) {
			return;
		}
		synchronized (this.lifecycleMonitor) {
			if (this.taskFuture != null) {
				return;
			}
			this.taskFuture = this.taskScheduler.scheduleAtFixedRate(this::notifyEmitters, this.period);
		}
	}

	private void notifyEmitters() {
		logger.debug(LogMessage.format("Notifying %s emitter(s)", this.emitters.size()));

		for (SseEmitter emitter : this.emitters) {
			if (Thread.currentThread().isInterrupted()) {
				return;
			}
			emitter.notifyOfHeartbeatTick(this.period);
		}
	}
}
