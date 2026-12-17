/*
 * Copyright 2002-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.r2dbc.connection;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.R2dbcBadGrammarException;
import io.r2dbc.spi.R2dbcDataIntegrityViolationException;
import io.r2dbc.spi.R2dbcException;
import io.r2dbc.spi.R2dbcNonTransientResourceException;
import io.r2dbc.spi.R2dbcPermissionDeniedException;
import io.r2dbc.spi.R2dbcRollbackException;
import io.r2dbc.spi.R2dbcTimeoutException;
import io.r2dbc.spi.R2dbcTransientResourceException;
import io.r2dbc.spi.TransactionDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import reactor.util.function.Tuples;

import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PermissionDeniedDataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.r2dbc.BadSqlGrammarException;
import org.springframework.r2dbc.UncategorizedR2dbcException;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import org.springframework.transaction.reactive.TransactionalOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ConnectionFactoryUtils}.
 *
 * @author Mark Paluch
 * @author Juergen Hoeller
 * @author Sharang Gupta
 */
class ConnectionFactoryUtilsTests {

	@Test
	void shouldTranslateTransientResourceException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcTransientResourceException(""));
		assertThat(exception).isExactlyInstanceOf(TransientDataAccessResourceException.class);
	}

	@Test
	void shouldTranslateRollbackException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcRollbackException());
		assertThat(exception).isExactlyInstanceOf(PessimisticLockingFailureException.class);

		exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcRollbackException("reason", "40001"));
		assertThat(exception).isExactlyInstanceOf(CannotAcquireLockException.class);
	}

	@Test
	void shouldTranslateTimeoutException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcTimeoutException());
		assertThat(exception).isExactlyInstanceOf(QueryTimeoutException.class);
	}

	@Test
	void shouldNotTranslateUnknownExceptions() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new MyTransientException());
		assertThat(exception).isExactlyInstanceOf(UncategorizedR2dbcException.class);
	}

	@Test
	void shouldTranslateNonTransientResourceException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcNonTransientResourceException());
		assertThat(exception).isExactlyInstanceOf(DataAccessResourceFailureException.class);
	}

	@Test
	void shouldTranslateIntegrityViolationException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcDataIntegrityViolationException());
		assertThat(exception).isExactlyInstanceOf(DataIntegrityViolationException.class);
	}

	static final List<Arguments> duplicateKeyErrorCodes = List.of(
			arguments("Oracle", "23505", 0),
			arguments("Oracle", "23000", 1),
			arguments("SAP HANA", "23000", 301),
			arguments("MySQL/MariaDB", "23000", 1062),
			arguments("MS SQL Server", "23000", 2601),
			arguments("MS SQL Server", "23000", 2627),
			arguments("Informix", "23000", -239),
			arguments("Informix", "23000", -268)
		);

	@ParameterizedTest
	@FieldSource("duplicateKeyErrorCodes")
	void shouldTranslateIntegrityViolationExceptionToDuplicateKeyException(String db, String sqlState, int errorCode) {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcDataIntegrityViolationException("reason", sqlState, errorCode));
		assertThat(exception).as(db).isExactlyInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void shouldTranslatePermissionDeniedException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcPermissionDeniedException());
		assertThat(exception).isExactlyInstanceOf(PermissionDeniedDataAccessException.class);
	}

	@Test
	void shouldTranslateBadSqlGrammarException() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("", "",
				new R2dbcBadGrammarException());
		assertThat(exception).isExactlyInstanceOf(BadSqlGrammarException.class);
	}

	@Test
	void messageGeneration() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("TASK",
				"SOME-SQL", new R2dbcTransientResourceException("MESSAGE"));
		assertThat(exception)
				.isExactlyInstanceOf(TransientDataAccessResourceException.class)
				.hasMessage("TASK; SQL [SOME-SQL]; MESSAGE");
	}

	@Test
	void messageGenerationNullSQL() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("TASK", null,
				new R2dbcTransientResourceException("MESSAGE"));
		assertThat(exception)
				.isExactlyInstanceOf(TransientDataAccessResourceException.class)
				.hasMessage("TASK; MESSAGE");
	}

	@Test
	void messageGenerationNullMessage() {
		Exception exception = ConnectionFactoryUtils.convertR2dbcException("TASK",
				"SOME-SQL", new R2dbcTransientResourceException());
		assertThat(exception)
				.isExactlyInstanceOf(TransientDataAccessResourceException.class)
				.hasMessage("TASK; SQL [SOME-SQL]; null");
	}

	@Test  // gh-37274
	void concurrentFirstAcquisitionsShareTheTransactionalConnection() {
		ConnectionFactory connectionFactory = mock();
		Connection firstConnection = closeableConnection();
		Connection secondConnection = closeableConnection();
		Sinks.One<Connection> firstCreation = Sinks.one();
		Sinks.One<Connection> secondCreation = Sinks.one();
		doReturn(firstCreation.asMono(), secondCreation.asMono()).when(connectionFactory).create();

		Mono.zip(ConnectionFactoryUtils.getConnection(connectionFactory),
				ConnectionFactoryUtils.getConnection(connectionFactory))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> firstCreation.tryEmitValue(firstConnection))
				.then(() -> secondCreation.tryEmitValue(secondConnection))
				.assertNext(connections -> {
					assertThat(connections.getT1()).isSameAs(firstConnection);
					assertThat(connections.getT2()).isSameAs(firstConnection);
				})
				.verifyComplete();

		verify(firstConnection).close();
		verify(secondConnection).close();
	}

	@Test  // gh-37274
	void concurrentFirstAcquisitionsShareTheConnectionOfAnEmptyBoundHolder() {
		ConnectionFactory connectionFactory = mock();
		Connection firstConnection = closeableConnection();
		Connection secondConnection = closeableConnection();
		Sinks.One<Connection> firstCreation = Sinks.one();
		Sinks.One<Connection> secondCreation = Sinks.one();
		doReturn(firstCreation.asMono(), secondCreation.asMono()).when(connectionFactory).create();
		ConnectionHolder emptyHolder = holderWithoutConnection(false);

		bind(connectionFactory, emptyHolder)
				.then(Mono.zip(ConnectionFactoryUtils.getConnection(connectionFactory),
						ConnectionFactoryUtils.getConnection(connectionFactory)))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> firstCreation.tryEmitValue(firstConnection))
				.then(() -> secondCreation.tryEmitValue(secondConnection))
				.assertNext(connections -> {
					assertThat(connections.getT1()).isSameAs(firstConnection);
					assertThat(connections.getT2()).isSameAs(firstConnection);
				})
				.verifyComplete();

		verify(firstConnection).close();
		verify(secondConnection).close();
	}

	@Test  // gh-37274
	void failedCloseOfSuperfluousConnectionDoesNotKeepBoundHolderOpen() {
		ConnectionFactory connectionFactory = mock();
		Connection firstConnection = closeableConnection();
		Connection secondConnection = mock();
		when(secondConnection.close()).thenReturn(Mono.error(new IllegalStateException("close failed")));
		Sinks.One<Connection> firstCreation = Sinks.one();
		Sinks.One<Connection> secondCreation = Sinks.one();
		doReturn(firstCreation.asMono(), secondCreation.asMono()).when(connectionFactory).create();

		Mono.zip(ConnectionFactoryUtils.getConnection(connectionFactory),
				ConnectionFactoryUtils.getConnection(connectionFactory).materialize())
				// The first acquisition gives its Connection back: no other one holds it.
				.flatMap(results -> ConnectionFactoryUtils
						.releaseConnection(results.getT1(), connectionFactory)
						.then(boundHolder(connectionFactory))
						.map(boundHolder -> Tuples.of(results.getT2(), boundHolder.isOpen())))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> firstCreation.tryEmitValue(firstConnection))
				.then(() -> secondCreation.tryEmitValue(secondConnection))
				.assertNext(result -> {
					assertThat(result.getT1().getThrowable())
							.isInstanceOf(DataAccessResourceFailureException.class);
					assertThat(result.getT2()).isFalse();
				})
				.verifyComplete();
	}

	@Test  // gh-37274
	void firstAcquisitionProvidesItsConnectionToAHolderResumedMeanwhile() {
		ConnectionFactory connectionFactory = mock();
		Connection connection = mock();
		Sinks.One<Connection> creation = Sinks.one();
		doReturn(creation.asMono()).when(connectionFactory).create();
		ConnectionHolder resumedHolder = holderWithoutConnection(true);
		AtomicReference<TransactionSynchronizationManager> manager = new AtomicReference<>();

		TransactionSynchronizationManager.forCurrentTransaction()
				.doOnNext(manager::set)
				.then(ConnectionFactoryUtils.getConnection(connectionFactory))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> manager.get().bindResource(connectionFactory, resumedHolder))
				.then(() -> creation.tryEmitValue(connection))
				.expectNext(connection)
				.verifyComplete();

		assertThat(resumedHolder.getConnection()).isSameAs(connection);
		assertThat(resumedHolder.isOpen()).isTrue();
		verify(connection, never()).close();
	}

	@Test  // gh-37274
	void concurrentAcquisitionsShareTheConnectionOfAResumedHolder() {
		ConnectionFactory connectionFactory = mock();
		Connection firstConnection = mock();
		Connection secondConnection = closeableConnection();
		Sinks.One<Connection> firstCreation = Sinks.one();
		Sinks.One<Connection> secondCreation = Sinks.one();
		doReturn(firstCreation.asMono(), secondCreation.asMono()).when(connectionFactory).create();
		ConnectionHolder resumedHolder = holderWithoutConnection(true);

		bind(connectionFactory, resumedHolder)
				.then(Mono.zip(ConnectionFactoryUtils.getConnection(connectionFactory),
						ConnectionFactoryUtils.getConnection(connectionFactory)))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> firstCreation.tryEmitValue(firstConnection))
				.then(() -> secondCreation.tryEmitValue(secondConnection))
				.assertNext(connections -> {
					assertThat(connections.getT1()).isSameAs(firstConnection);
					assertThat(connections.getT2()).isSameAs(firstConnection);
				})
				.verifyComplete();

		assertThat(resumedHolder.getConnection()).isSameAs(firstConnection);
		verify(firstConnection, never()).close();
		verify(secondConnection).close();
	}

	@Test  // gh-37274
	void concurrentFirstAcquisitionsOfTheSameConnectionBothHoldIt() {
		ConnectionFactory connectionFactory = mock();
		Connection connection = closeableConnection();
		Sinks.One<Connection> firstCreation = Sinks.one();
		Sinks.One<Connection> secondCreation = Sinks.one();
		doReturn(firstCreation.asMono(), secondCreation.asMono()).when(connectionFactory).create();

		Mono.zip(ConnectionFactoryUtils.getConnection(connectionFactory),
				ConnectionFactoryUtils.getConnection(connectionFactory))
				// One acquisition gives the Connection back: the other one still holds it.
				.flatMap(connections -> ConnectionFactoryUtils
						.releaseConnection(connections.getT1(), connectionFactory)
						.then(boundHolder(connectionFactory))
						.map(ConnectionHolder::isOpen))
				.as(transactionalOperator()::transactional)
				.as(StepVerifier::create)
				.then(() -> firstCreation.tryEmitValue(connection))
				.then(() -> secondCreation.tryEmitValue(connection))
				.expectNext(true)
				.verifyComplete();

		verify(connection).close();
	}

	private static TransactionalOperator transactionalOperator() {
		return TransactionalOperator.create(new R2dbcTransactionManager(transactionConnectionFactory()));
	}

	private static Mono<Void> bind(ConnectionFactory connectionFactory, ConnectionHolder holder) {
		return TransactionSynchronizationManager.forCurrentTransaction()
				.doOnNext(manager -> manager.bindResource(connectionFactory, holder))
				.then();
	}

	private static Mono<ConnectionHolder> boundHolder(ConnectionFactory connectionFactory) {
		return TransactionSynchronizationManager.forCurrentTransaction()
				.map(manager -> (ConnectionHolder) manager.getResource(connectionFactory));
	}

	private static ConnectionHolder holderWithoutConnection(boolean synchronizedWithTransaction) {
		ConnectionHolder holder = new ConnectionHolder(mock());
		holder.setConnection(null);
		holder.setSynchronizedWithTransaction(synchronizedWithTransaction);
		return holder;
	}

	private static ConnectionFactory transactionConnectionFactory() {
		Connection connection = mock();
		when(connection.beginTransaction(any(TransactionDefinition.class))).thenReturn(Mono.empty());
		when(connection.commitTransaction()).thenReturn(Mono.empty());
		when(connection.rollbackTransaction()).thenReturn(Mono.empty());
		when(connection.close()).thenReturn(Mono.empty());
		ConnectionFactory connectionFactory = mock();
		doReturn(Mono.just(connection)).when(connectionFactory).create();
		return connectionFactory;
	}

	private static Connection closeableConnection() {
		Connection connection = mock();
		when(connection.close()).thenReturn(Mono.empty());
		return connection;
	}


	@SuppressWarnings("serial")
	private static class MyTransientException extends R2dbcException {
	}

}
