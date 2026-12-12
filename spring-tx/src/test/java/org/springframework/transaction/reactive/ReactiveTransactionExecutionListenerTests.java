/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.transaction.reactive;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ReactiveTransactionExecutionListenerTests {

	private final List<Invocation> invocations = new ArrayList<>();


	@ParameterizedTest
	@MethodSource("listenerFailures")
	void listenerFailureDoesNotAffectTransaction(String callback, Throwable listenerFailure) {
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, true);
		tm.logger = mock();
		addListeners(tm, callback, listenerFailure);
		boolean rollback = callback.endsWith("Rollback");

		tm.getReactiveTransaction(null)
				.flatMap(transaction -> rollback ? tm.rollback(transaction) : tm.commit(transaction))
				.contextWrite(TransactionContextManager.createTransactionContext())
				.as(StepVerifier::create)
				.verifyComplete();

		assertThat(tm.begin).isTrue();
		assertThat(tm.commit).isEqualTo(!rollback);
		assertThat(tm.rollback).isEqualTo(rollback);
		assertThat(tm.cleanup).isTrue();
		assertThat(this.invocations.get(0).transaction().isCompleted()).isTrue();
		assertCallbacks(null, "beforeBegin", "afterBegin",
				rollback ? "beforeRollback" : "beforeCommit",
				rollback ? "afterRollback" : "afterCommit");
		verify(tm.logger).error("TransactionExecutionListener." + callback + " threw exception", listenerFailure);
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void beginFailureIsNotReplacedByListenerFailure(Throwable listenerFailure) {
		CannotCreateTransactionException beginFailure = new CannotCreateTransactionException("begin failed");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, true) {
			@Override
			protected Mono<Void> doBegin(TransactionSynchronizationManager synchronizationManager,
					Object transaction, TransactionDefinition definition) {

				return Mono.error(beginFailure);
			}
		};
		addListeners(tm, "afterBegin", listenerFailure);

		tm.getReactiveTransaction(null)
				.contextWrite(TransactionContextManager.createTransactionContext())
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(beginFailure));

		assertThat(tm.begin).isFalse();
		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isFalse();
		assertThat(tm.cleanup).isFalse();
		assertCallbacks(beginFailure, "beforeBegin", "afterBegin");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void commitFailureIsNotReplacedByListenerFailure(Throwable listenerFailure) {
		TransactionSystemException commitFailure = new TransactionSystemException("commit failed");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(
				false, message -> commitFailure, null);
		addListeners(tm, "afterCommit", listenerFailure);

		verifyCommitFailure(tm, commitFailure);

		assertThat(tm.rollback).isFalse();
		assertCallbacks(commitFailure, "beforeBegin", "afterBegin", "beforeCommit", "afterCommit");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void rollbackFailureIsNotReplacedByListenerFailure(Throwable listenerFailure) {
		TransactionSystemException rollbackFailure = new TransactionSystemException("rollback failed");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(
				false, null, message -> rollbackFailure);
		addListeners(tm, "afterRollback", listenerFailure);

		tm.getReactiveTransaction(null).flatMap(tm::rollback)
				.contextWrite(TransactionContextManager.createTransactionContext())
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(rollbackFailure));

		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isTrue();
		assertThat(tm.cleanup).isTrue();
		assertThat(this.invocations.get(0).transaction().isCompleted()).isTrue();
		assertCallbacks(rollbackFailure, "beforeBegin", "afterBegin", "beforeRollback", "afterRollback");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void unexpectedRollbackIsNotReplacedByListenerFailure(Throwable listenerFailure) {
		UnexpectedRollbackException failure = new UnexpectedRollbackException("commit rolled back");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, message -> failure, null);
		addListeners(tm, "afterRollback", listenerFailure);

		verifyCommitFailure(tm, failure);

		assertThat(tm.rollback).isFalse();
		assertCallbacks(null, "beforeBegin", "afterBegin", "beforeCommit", "afterRollback");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void commitExceptionSurvivesRollbackListenerFailure(Throwable listenerFailure) {
		IllegalStateException commitFailure = new IllegalStateException("commit failed");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(
				false, message -> commitFailure, null);
		addListeners(tm, "afterRollback", listenerFailure);

		verifyCommitFailure(tm, commitFailure);

		assertThat(tm.rollback).isTrue();
		assertCallbacks(null, "beforeBegin", "afterBegin", "beforeCommit", "afterRollback");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void rollbackAfterCommitFailureIsNotReplacedByListenerFailure(Throwable listenerFailure) {
		IllegalStateException commitFailure = new IllegalStateException("commit failed");
		TransactionSystemException rollbackFailure = new TransactionSystemException("rollback failed");
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(
				false, message -> commitFailure, message -> rollbackFailure);
		addListeners(tm, "afterRollback", listenerFailure);

		verifyCommitFailure(tm, rollbackFailure);

		assertThat(tm.rollback).isTrue();
		assertCallbacks(rollbackFailure, "beforeBegin", "afterBegin", "beforeCommit", "afterRollback");
	}

	@ParameterizedTest
	@MethodSource("beginListenerFailures")
	void requiresNewRestoresOuterTransactionAfterListenerFailure(String callback, Throwable listenerFailure) {
		SuspendingTransactionManager tm = new SuspendingTransactionManager(null);
		addListeners(tm, callback, listenerFailure);
		DefaultTransactionDefinition definition =
				new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		withOuterTransaction(tm, tm.getReactiveTransaction(definition).flatMap(tm::commit))
				.as(StepVerifier::create)
				.verifyComplete();

		assertThat(tm.begin).isTrue();
		assertThat(tm.commit).isTrue();
		assertThat(tm.rollback).isFalse();
		assertThat(tm.cleanup).isTrue();
		assertThat(tm.suspends).isEqualTo(1);
		assertThat(tm.resumes).isEqualTo(1);
		assertCallbacks(null, "beforeBegin", "afterBegin", "beforeCommit", "afterCommit");
	}

	@ParameterizedTest
	@MethodSource("callbackExceptions")
	void requiresNewRestoresOuterTransactionAfterBeginAndListenerFailure(Throwable listenerFailure) {
		CannotCreateTransactionException beginFailure = new CannotCreateTransactionException("begin failed");
		SuspendingTransactionManager tm = new SuspendingTransactionManager(beginFailure);
		addListeners(tm, "afterBegin", listenerFailure);
		DefaultTransactionDefinition definition =
				new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		withOuterTransaction(tm, tm.getReactiveTransaction(definition).then())
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(beginFailure));

		assertThat(tm.begin).isFalse();
		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isFalse();
		assertThat(tm.cleanup).isFalse();
		assertThat(tm.suspends).isEqualTo(1);
		assertThat(tm.resumes).isEqualTo(1);
		assertCallbacks(beginFailure, "beforeBegin", "afterBegin");
	}

	@ParameterizedTest
	@MethodSource("rollbackListenerFailures")
	void cancellationRollsBackDespiteListenerFailure(String callback, Throwable listenerFailure) {
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, true);
		addListeners(tm, callback, listenerFailure);
		TransactionalOperator operator = TransactionalOperator.create(tm);
		AtomicBoolean subscribed = new AtomicBoolean();
		AtomicBoolean cancelled = new AtomicBoolean();

		Mono.<Void>never()
				.doOnSubscribe(subscription -> subscribed.set(true))
				.doOnCancel(() -> cancelled.set(true))
				.as(operator::transactional)
				.as(StepVerifier::create)
				.then(() -> assertThat(subscribed).isTrue())
				.thenCancel()
				.verify();

		assertThat(cancelled).isTrue();
		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isTrue();
		assertThat(tm.cleanup).isTrue();
		assertThat(this.invocations.get(0).transaction().isCompleted()).isTrue();
		assertCallbacks(null, "beforeBegin", "afterBegin", "beforeRollback", "afterRollback");
	}

	@ParameterizedTest
	@MethodSource("rollbackListenerFailures")
	void applicationFailureIsNotReplacedByRollbackListenerFailure(String callback, Throwable listenerFailure) {
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, true);
		addListeners(tm, callback, listenerFailure);
		TransactionalOperator operator = TransactionalOperator.create(tm);
		IllegalArgumentException applicationFailure = new IllegalArgumentException("application failed");

		Mono.error(applicationFailure).as(operator::transactional)
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(applicationFailure));

		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isTrue();
		assertThat(tm.cleanup).isTrue();
		assertCallbacks(null, "beforeBegin", "afterBegin", "beforeRollback", "afterRollback");
	}

	@Test
	void synchronizationCanStillPreventCommit() {
		ReactiveTestTransactionManager tm = new ReactiveTestTransactionManager(false, true);
		IllegalStateException failure = new IllegalStateException("synchronization failed");

		tm.getReactiveTransaction(null)
				.flatMap(transaction -> TransactionSynchronizationManager.forCurrentTransaction()
						.doOnNext(synchronizationManager -> synchronizationManager.registerSynchronization(
								new TransactionSynchronization() {
									@Override
									public Mono<Void> beforeCommit(boolean readOnly) {
										return Mono.error(failure);
									}
								}))
						.then(tm.commit(transaction)))
				.contextWrite(TransactionContextManager.createTransactionContext())
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(failure));

		assertThat(tm.commit).isFalse();
		assertThat(tm.rollback).isTrue();
		assertThat(tm.cleanup).isTrue();
	}


	private static Stream<Arguments> listenerFailures() {
		return Stream.of("beforeBegin", "afterBegin", "beforeCommit", "afterCommit", "beforeRollback", "afterRollback")
				.flatMap(callback -> callbackExceptions().map(failure -> Arguments.of(callback, failure)));
	}

	private static Stream<Arguments> beginListenerFailures() {
		return Stream.of("beforeBegin", "afterBegin")
				.flatMap(callback -> callbackExceptions().map(failure -> Arguments.of(callback, failure)));
	}

	private static Stream<Arguments> rollbackListenerFailures() {
		return Stream.of("beforeRollback", "afterRollback")
				.flatMap(callback -> callbackExceptions().map(failure -> Arguments.of(callback, failure)));
	}

	private static Stream<Throwable> callbackExceptions() {
		return Stream.of(new IllegalStateException("listener failed"), new AssertionError("listener failed"));
	}

	private void verifyCommitFailure(ReactiveTestTransactionManager tm, Throwable failure) {
		tm.getReactiveTransaction(null).flatMap(tm::commit)
				.contextWrite(TransactionContextManager.createTransactionContext())
				.as(StepVerifier::create)
				.verifyErrorSatisfies(ex -> assertThat(ex).isSameAs(failure));

		assertThat(tm.commit).isTrue();
		assertThat(tm.cleanup).isTrue();
		assertThat(this.invocations.get(0).transaction().isCompleted()).isTrue();
	}

	private void addListeners(ReactiveTestTransactionManager tm, String callback, Throwable failure) {
		tm.addListener(recordingListener("first", callback, failure));
		tm.addListener(recordingListener("second", null, null));
	}

	private TransactionExecutionListener recordingListener(
			String name, @Nullable String failOn, @Nullable Throwable listenerFailure) {

		return mock(TransactionExecutionListener.class, invocation -> {
			String callback = invocation.getMethod().getName();
			TransactionExecution transaction = invocation.getArgument(0);
			Throwable failure = (invocation.getArguments().length == 2 ? invocation.getArgument(1) : null);
			this.invocations.add(new Invocation(name, callback, transaction, failure));
			if (listenerFailure != null && callback.equals(failOn)) {
				throw listenerFailure;
			}
			return null;
		});
	}

	private void assertCallbacks(@Nullable Throwable finalFailure, String... callbacks) {
		List<String> expected = Arrays.stream(callbacks)
				.flatMap(callback -> Stream.of("first:" + callback, "second:" + callback))
				.toList();
		assertThat(this.invocations).extracting(invocation -> invocation.listener() + ":" + invocation.callback())
				.containsExactlyElementsOf(expected);
		TransactionExecution transaction = this.invocations.get(0).transaction();
		String lastCallback = callbacks[callbacks.length - 1];
		assertThat(this.invocations).allSatisfy(invocation -> {
			assertThat(invocation.transaction()).isSameAs(transaction);
			Throwable expectedFailure = (invocation.callback().equals(lastCallback) ? finalFailure : null);
			assertThat(invocation.failure()).isSameAs(expectedFailure);
		});
	}

	private Mono<Void> withOuterTransaction(SuspendingTransactionManager tm, Mono<Void> operation) {
		return TransactionSynchronizationManager.forCurrentTransaction().flatMap(synchronizationManager -> {
			synchronizationManager.bindResource(tm.resourceKey, tm.outerResource);
			synchronizationManager.initSynchronization();
			synchronizationManager.setCurrentTransactionName("outer");
			synchronizationManager.setActualTransactionActive(true);
			return operation
					.doOnSuccess(ignore -> assertOuterTransactionRestored(tm, synchronizationManager))
					.doOnError(ex -> assertOuterTransactionRestored(tm, synchronizationManager));
		}).contextWrite(TransactionContextManager.createTransactionContext());
	}

	private void assertOuterTransactionRestored(
			SuspendingTransactionManager tm, TransactionSynchronizationManager synchronizationManager) {

		assertThat(synchronizationManager.getResource(tm.resourceKey)).isSameAs(tm.outerResource);
		assertThat(synchronizationManager.isSynchronizationActive()).isTrue();
		assertThat(synchronizationManager.isActualTransactionActive()).isTrue();
		assertThat(synchronizationManager.getCurrentTransactionName()).isEqualTo("outer");
	}


	private record Invocation(String listener, String callback,
			TransactionExecution transaction, @Nullable Throwable failure) {
	}


	@SuppressWarnings("serial")
	private static final class SuspendingTransactionManager extends ReactiveTestTransactionManager {

		private final Object resourceKey = new Object();

		private final Object outerResource = new Object();

		private final Object innerResource = new Object();

		private final @Nullable RuntimeException beginFailure;

		private int suspends;

		private int resumes;

		SuspendingTransactionManager(@Nullable RuntimeException beginFailure) {
			super(true, true);
			this.beginFailure = beginFailure;
		}

		@Override
		protected Mono<Object> doSuspend(TransactionSynchronizationManager synchronizationManager, Object transaction) {
			return Mono.fromSupplier(() -> {
				this.suspends++;
				return synchronizationManager.unbindResource(this.resourceKey);
			});
		}

		@Override
		protected Mono<Void> doBegin(TransactionSynchronizationManager synchronizationManager,
				Object transaction, TransactionDefinition definition) {

			if (this.beginFailure != null) {
				return Mono.error(this.beginFailure);
			}
			return super.doBegin(synchronizationManager, transaction, definition)
					.doOnSuccess(ignore -> synchronizationManager.bindResource(this.resourceKey, this.innerResource));
		}

		@Override
		protected Mono<Void> doResume(TransactionSynchronizationManager synchronizationManager,
				@Nullable Object transaction, Object suspendedResources) {

			return Mono.fromRunnable(() -> {
				this.resumes++;
				synchronizationManager.bindResource(this.resourceKey, suspendedResources);
			});
		}

		@Override
		protected Mono<Void> doCleanupAfterCompletion(
				TransactionSynchronizationManager synchronizationManager, Object transaction) {

			return super.doCleanupAfterCompletion(synchronizationManager, transaction)
					.doOnSuccess(ignore -> assertThat(synchronizationManager.unbindResource(this.resourceKey))
							.isSameAs(this.innerResource));
		}
	}

}
