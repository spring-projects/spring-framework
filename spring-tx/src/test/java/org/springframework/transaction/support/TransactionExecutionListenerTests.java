/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.transaction.support;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import org.springframework.transaction.SavepointManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.UnexpectedRollbackException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatRuntimeException;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class TransactionExecutionListenerTests {

	@AfterEach
	void verifySynchronizationState() {
		assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
		assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
	}

	@ParameterizedTest
	@MethodSource("failingCallbacks")
	void listenerFailureDoesNotInterruptTransactionOrOtherListeners(String callback, Throwable failure) {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		manager.logger = mock();
		TransactionExecutionListener first = mock();
		TransactionExecutionListener failing = failingListener(callback, failure);
		TransactionExecutionListener last = mock();
		manager.addListener(first);
		manager.addListener(failing);
		manager.addListener(last);

		TransactionStatus status = manager.getTransaction(null);
		boolean rollback = callback.endsWith("Rollback");
		if (rollback) {
			manager.rollback(status);
		}
		else {
			manager.commit(status);
		}

		assertThat(manager.begin).isTrue();
		assertThat(manager.commit).isEqualTo(!rollback);
		assertThat(manager.rollback).isEqualTo(rollback);
		verify(manager).doCleanupAfterCompletion(any());
		assertThat(status.isCompleted()).isTrue();
		assertCallbacksInOrder(status, rollback, first, failing, last);
		verify(manager.logger).error("TransactionExecutionListener." + callback + " threw exception", failure);
	}

	static Stream<Arguments> failingCallbacks() {
		return Stream.of("beforeBegin", "afterBegin", "beforeCommit", "afterCommit", "beforeRollback", "afterRollback")
				.flatMap(callback -> Stream.of(
						new IllegalStateException("Listener failure"), new AssertionError("Listener failure"))
						.map(failure -> arguments(callback, failure)));
	}

	@Test
	void beginFailureIsNotReplacedByListenerFailure() {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		RuntimeException failure = new TransactionSystemException("Begin failure");
		doThrow(failure).when(manager).doBegin(any(), any());
		TransactionExecutionListener observer = addListeners(manager, "afterBegin");

		assertThatRuntimeException().isThrownBy(() -> manager.getTransaction(null)).isSameAs(failure);

		verify(observer).afterBegin(any(), same(failure));
		assertThat(manager.commit).isFalse();
		assertThat(manager.rollback).isFalse();
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void commitFailureIsNotReplacedByListenerFailure(boolean rollbackOnCommitFailure) {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		RuntimeException failure = new TransactionSystemException("Commit failure");
		doThrow(failure).when(manager).doCommit(any());
		manager.setRollbackOnCommitFailure(rollbackOnCommitFailure);
		String callback = (rollbackOnCommitFailure ? "afterRollback" : "afterCommit");
		TransactionExecutionListener observer = addListeners(manager, callback);
		TransactionStatus status = manager.getTransaction(null);

		assertThatRuntimeException().isThrownBy(() -> manager.commit(status)).isSameAs(failure);

		if (rollbackOnCommitFailure) {
			verify(observer).afterRollback(status, null);
		}
		else {
			verify(observer).afterCommit(status, failure);
		}
		assertThat(manager.rollback).isEqualTo(rollbackOnCommitFailure);
		verify(manager).doCleanupAfterCompletion(any());
		assertThat(status.isCompleted()).isTrue();
	}

	@Test
	void rollbackFailureIsNotReplacedByListenerFailure() {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		RuntimeException failure = new TransactionSystemException("Rollback failure");
		doThrow(failure).when(manager).doRollback(any());
		TransactionExecutionListener observer = addListeners(manager, "afterRollback");
		TransactionStatus status = manager.getTransaction(null);

		assertThatRuntimeException().isThrownBy(() -> manager.rollback(status)).isSameAs(failure);

		verify(observer).afterRollback(status, failure);
		verify(manager).doCleanupAfterCompletion(any());
		assertThat(status.isCompleted()).isTrue();
	}

	@Test
	void savepointFailureIsNotReplacedByListenerFailure() {
		SavepointManager savepointManager = mock();
		RuntimeException failure = new TransactionSystemException("Savepoint failure");
		when(savepointManager.createSavepoint()).thenThrow(failure);
		TestTransactionManager manager = spy(new TestTransactionManager(true, true));
		when(manager.doGetTransaction()).thenReturn(savepointManager);
		manager.setNestedTransactionAllowed(true);
		TransactionExecutionListener observer = addListeners(manager, "afterBegin");
		DefaultTransactionDefinition definition =
				new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_NESTED);

		assertThatRuntimeException().isThrownBy(() -> manager.getTransaction(definition)).isSameAs(failure);

		verify(observer).afterBegin(any(), same(failure));
	}

	@Test
	void unexpectedRollbackIsNotReplacedByListenerFailure() {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		RuntimeException failure = new UnexpectedRollbackException("Commit rolled back");
		doThrow(failure).when(manager).doCommit(any());
		TransactionExecutionListener observer = addListeners(manager, "afterRollback");
		TransactionStatus status = manager.getTransaction(null);

		assertThatRuntimeException().isThrownBy(() -> manager.commit(status)).isSameAs(failure);

		verify(observer).afterRollback(status, null);
		verify(manager).doCleanupAfterCompletion(any());
		assertThat(status.isCompleted()).isTrue();
	}

	@Test
	void rollbackAfterCommitFailureIsNotReplacedByListenerFailure() {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		doThrow(new IllegalStateException("Commit failure")).when(manager).doCommit(any());
		RuntimeException failure = new TransactionSystemException("Rollback failure");
		doThrow(failure).when(manager).doRollback(any());
		TransactionExecutionListener observer = addListeners(manager, "afterRollback");
		TransactionStatus status = manager.getTransaction(null);

		assertThatRuntimeException().isThrownBy(() -> manager.commit(status)).isSameAs(failure);

		verify(observer).afterRollback(status, failure);
		verify(manager).doRollback(any());
		verify(manager).doCleanupAfterCompletion(any());
		assertThat(status.isCompleted()).isTrue();
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void synchronizationFailuresStillPropagate(boolean beforeCommit) {
		TestTransactionManager manager = spy(new TestTransactionManager(false, true));
		manager.setTransactionSynchronization(AbstractPlatformTransactionManager.SYNCHRONIZATION_ALWAYS);
		RuntimeException failure = new IllegalStateException("Synchronization failure");

		assertThatRuntimeException().isThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status ->
				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
					@Override
					public void beforeCommit(boolean readOnly) {
						if (beforeCommit) {
							throw failure;
						}
					}
					@Override
					public void afterCommit() {
						if (!beforeCommit) {
							throw failure;
						}
					}
				}))).isSameAs(failure);

		assertThat(manager.commit).isEqualTo(!beforeCommit);
		assertThat(manager.rollback).isEqualTo(beforeCommit);
		verify(manager).doCleanupAfterCompletion(any());
	}

	private static TransactionExecutionListener addListeners(TestTransactionManager manager, String callback) {
		manager.addListener(failingListener(callback, new IllegalStateException("Listener failure")));
		TransactionExecutionListener observer = mock();
		manager.addListener(observer);
		return observer;
	}

	private static TransactionExecutionListener failingListener(String callback, Throwable failure) {
		return mock(TransactionExecutionListener.class, invocation -> {
			if (invocation.getMethod().getName().equals(callback)) {
				throw failure;
			}
			return null;
		});
	}

	private static void assertCallbacksInOrder(TransactionStatus status, boolean rollback,
			TransactionExecutionListener... listeners) {

		InOrder order = inOrder((Object[]) listeners);
		for (TransactionExecutionListener listener : listeners) {
			order.verify(listener).beforeBegin(status);
		}
		for (TransactionExecutionListener listener : listeners) {
			order.verify(listener).afterBegin(status, null);
		}
		for (TransactionExecutionListener listener : listeners) {
			if (rollback) {
				order.verify(listener).beforeRollback(status);
			}
			else {
				order.verify(listener).beforeCommit(status);
			}
		}
		for (TransactionExecutionListener listener : listeners) {
			if (rollback) {
				order.verify(listener).afterRollback(status, null);
			}
			else {
				order.verify(listener).afterCommit(status, null);
			}
		}
		verifyNoMoreInteractions((Object[]) listeners);
	}

}
