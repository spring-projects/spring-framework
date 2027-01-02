/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.jdbc.datasource;

import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class TransactionExecutionListenerIntegrationTests {

	@AutoClose("shutdown")
	final EmbeddedDatabase database = new EmbeddedDatabaseBuilder()
			.generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();

	private final JdbcTemplate jdbc = new JdbcTemplate(this.database);

	private final DataSourceTransactionManager tm = new DataSourceTransactionManager(this.database);

	private final IllegalStateException failure = new IllegalStateException("beforeRollback");


	@BeforeEach
	void setUp() {
		this.jdbc.execute("create table entries (id integer)");
		this.tm.addListener(new TransactionExecutionListener() {
			@Override
			public void beforeRollback(TransactionExecution transaction) {
				throw failure;
			}
		});
	}

	@Test
	void rollbackWhenBeforeRollbackFails() {
		TransactionTemplate transaction = new TransactionTemplate(this.tm);

		assertThatIllegalStateException().isThrownBy(() -> transaction.executeWithoutResult(status -> {
			this.jdbc.update("insert into entries values (1)");
			status.setRollbackOnly();
		})).isSameAs(this.failure);

		assertThat(this.jdbc.queryForList("select id from entries", Integer.class)).isEmpty();
	}

	@Test
	void rollbackToSavepointWhenBeforeRollbackFails() {
		TransactionTemplate transaction = new TransactionTemplate(this.tm);
		transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);

		transaction.executeWithoutResult(outer -> {
			this.jdbc.update("insert into entries values (1)");
			assertThatIllegalStateException().isThrownBy(() -> transaction.executeWithoutResult(inner -> {
				this.jdbc.update("insert into entries values (2)");
				inner.setRollbackOnly();
			})).isSameAs(this.failure);
		});

		assertThat(this.jdbc.queryForList("select id from entries", Integer.class)).containsExactly(1);
	}

}
