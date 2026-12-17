/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.jdbc.core;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.jdbc.core.test.ConcretePerson;
import org.springframework.jdbc.core.test.ConstructorPerson;
import org.springframework.jdbc.core.test.ConstructorPersonWithGenerics;
import org.springframework.jdbc.core.test.ConstructorPersonWithSetters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SimplePropertyRowMapper}.
 *
 * @author Juergen Hoeller
 * @since 6.1
 */
class SimplePropertyRowMapperTests extends AbstractRowMapperTests {

	@Test
	void staticQueryWithDataClass() throws Exception {
		Mock mock = new Mock();
		ConstructorPerson person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(ConstructorPerson.class));
		verifyPerson(person);

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithDataClassAndGenerics() throws Exception {
		Mock mock = new Mock();
		ConstructorPersonWithGenerics person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(ConstructorPersonWithGenerics.class));
		assertThat(person.name()).isEqualTo("Bubba");
		assertThat(person.age()).isEqualTo(22L);
		assertThat(person.birthDate()).usingComparator(Date::compareTo).isEqualTo(new Date(1221222L));
		assertThat(person.balance()).containsExactly(new BigDecimal("1234.56"));

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithDataClassAndSetters() throws Exception {
		Mock mock = new Mock(MockType.FOUR);
		ConstructorPersonWithSetters person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birthdate, balance from people",
				new SimplePropertyRowMapper<>(ConstructorPersonWithSetters.class));
		assertThat(person.name()).isEqualTo("BUBBA");
		assertThat(person.age()).isEqualTo(22L);
		assertThat(person.birthDate()).usingComparator(Date::compareTo).isEqualTo(new Date(1221222L));
		assertThat(person.balance()).isEqualTo(new BigDecimal("1234.56"));

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithPlainSetters() throws Exception {
		Mock mock = new Mock();
		ConcretePerson person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(ConcretePerson.class));
		verifyPerson(person);

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithDataRecord() throws Exception {
		Mock mock = new Mock();
		RecordPerson person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(RecordPerson.class));
		verifyPerson(person);

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithDataFields() throws Exception {
		Mock mock = new Mock();
		FieldPerson person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(FieldPerson.class));
		verifyPerson(person);

		mock.verifyClosed();
	}

	@Test
	void staticQueryWithIncompleteDataFields() throws Exception {
		Mock mock = new Mock();
		IncompleteFieldPerson person = mock.getJdbcTemplate().queryForObject(
				"select name, age, birth_date, balance from people",
				new SimplePropertyRowMapper<>(IncompleteFieldPerson.class));
		verifyPerson(person);

		mock.verifyClosed();
	}

	@Test
	void mapRowWithDuplicateColumnLabelForDataRecord() throws Exception {
		ResultSet rs = resultSetWithDuplicateIdColumn();
		RecordOrder order = new SimplePropertyRowMapper<>(RecordOrder.class).mapRow(rs, 0);
		assertThat(order).isEqualTo(new RecordOrder(1L, "book"));
		verify(rs, never()).findColumn(anyString());
	}

	@Test
	void mapRowResolvesConstructorColumnViaMetadata() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(1);
		when(rsmd.getColumnLabel(1)).thenReturn("first_name");
		when(rs.getString(1)).thenReturn("John");

		FirstNameRecord person = new SimplePropertyRowMapper<>(FirstNameRecord.class).mapRow(rs, 0);
		assertThat(person.firstName()).isEqualTo("John");
		verify(rs, never()).findColumn(anyString());
	}

	@Test
	void mapRowPrefersUnderscoredConstructorColumnOverDirectMatch() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(2);
		when(rsmd.getColumnLabel(1)).thenReturn("firstName");
		when(rsmd.getColumnLabel(2)).thenReturn("first_name");
		when(rs.getString(1)).thenReturn("direct");
		when(rs.getString(2)).thenReturn("underscored");

		FirstNameRecord person = new SimplePropertyRowMapper<>(FirstNameRecord.class).mapRow(rs, 0);
		assertThat(person.firstName()).isEqualTo("underscored");
		verify(rs, never()).findColumn(anyString());
	}

	@Test
	void mapRowFallsBackToFindColumnForConstructorParameter() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(1);
		when(rsmd.getColumnLabel(1)).thenReturn("unrelated");
		when(rs.findColumn("first_name")).thenThrow(new SQLException());
		when(rs.findColumn("firstName")).thenReturn(1);
		when(rs.getString(1)).thenReturn("John");

		FirstNameRecord person = new SimplePropertyRowMapper<>(FirstNameRecord.class).mapRow(rs, 0);
		assertThat(person.firstName()).isEqualTo("John");
		verify(rs).findColumn("first_name");
		verify(rs).findColumn("firstName");
	}

	@Test
	void mapRowPropagatesFindColumnExceptionForMissingConstructorParameter() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		SQLException ex = new SQLException("No such column");
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(1);
		when(rsmd.getColumnLabel(1)).thenReturn("unrelated");
		when(rs.findColumn("first_name")).thenThrow(new SQLException());
		when(rs.findColumn("firstName")).thenThrow(ex);

		assertThatExceptionOfType(SQLException.class).isThrownBy(() ->
				new SimplePropertyRowMapper<>(FirstNameRecord.class).mapRow(rs, 0)).isSameAs(ex);
	}

	@Test
	void mapRowWithDuplicateColumnLabelForFinalFields() throws Exception {
		ResultSet rs = resultSetWithDuplicateIdColumn();
		FinalFieldOrder order = new SimplePropertyRowMapper<>(FinalFieldOrder.class).mapRow(rs, 0);
		assertThat(order.id).isEqualTo(1L);
		assertThat(order.item).isEqualTo("book");
	}

	@ParameterizedTest
	@ValueSource(strings = {"name", "NAME"})
	void mapRowWithDuplicateColumnLabelForSetter(String duplicateLabel) throws Exception {
		// The setters for constructor properties throw UnsupportedOperationException.
		// "name" resolves to setName() via a direct match; "NAME", via a de-underscored match.
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(4);
		when(rsmd.getColumnLabel(1)).thenReturn("name");
		when(rsmd.getColumnLabel(2)).thenReturn("age");
		when(rsmd.getColumnLabel(3)).thenReturn("balance");
		when(rsmd.getColumnLabel(4)).thenReturn(duplicateLabel);
		when(rs.findColumn("name")).thenReturn(1);
		when(rs.findColumn("age")).thenReturn(2);
		when(rs.findColumn("balance")).thenReturn(3);
		when(rs.getString(1)).thenReturn("Bubba");
		when(rs.getLong(2)).thenReturn(22L);
		when(rs.getBigDecimal(3)).thenReturn(new BigDecimal("1234.56"));
		// Duplicate column: must not be mapped
		when(rs.getString(4)).thenReturn("Jane");

		ConstructorPersonWithSetters person =
				new SimplePropertyRowMapper<>(ConstructorPersonWithSetters.class).mapRow(rs, 0);
		assertThat(person.name()).isEqualTo("BUBBA");
		assertThat(person.age()).isEqualTo(22L);
		assertThat(person.balance()).isEqualTo(new BigDecimal("1234.56"));
	}

	@Test
	void mapRowWithDuplicateColumnLabelForReadOnlyPropertyViaCaseInsensitiveMatch() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(2);
		// The label only matches the property via the case-insensitive fallback in getDescriptor().
		when(rsmd.getColumnLabel(1)).thenReturn("firstname");
		when(rsmd.getColumnLabel(2)).thenReturn("firstname");
		when(rs.findColumn("first_name")).thenThrow(new SQLException());
		when(rs.findColumn("firstName")).thenReturn(1);
		when(rs.getString(1)).thenReturn("John");
		// Duplicate column: must not be mapped
		when(rs.getString(2)).thenReturn("Jane");

		ReadOnlyPerson person = new SimplePropertyRowMapper<>(ReadOnlyPerson.class).mapRow(rs, 0);
		assertThat(person.getFirstName()).isEqualTo("John");
	}

	@ParameterizedTest
	@ValueSource(strings = {"firstName", "first_name", "firstname", "FIRSTNAME"})
	void mapRowWithReadOnlyPropertyAndField(String label) throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(1);
		when(rsmd.getColumnLabel(1)).thenReturn(label);
		when(rs.getString(1)).thenReturn("John");

		ReadOnlyFieldPerson person =
				new SimplePropertyRowMapper<>(ReadOnlyFieldPerson.class).mapRow(rs, 0);
		assertThat(person.getFirstName()).isEqualTo("John");
	}

	@Test
	void mapRowWithReadOnlyPropertyWithoutField() throws Exception {
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(2);
		// Matches getClass() via the case-insensitive fallback in getDescriptor().
		when(rsmd.getColumnLabel(1)).thenReturn("class");
		when(rsmd.getColumnLabel(2)).thenReturn("first_name");
		when(rs.getString(2)).thenReturn("John");

		ReadOnlyFieldPerson person =
				new SimplePropertyRowMapper<>(ReadOnlyFieldPerson.class).mapRow(rs, 0);
		assertThat(person.getFirstName()).isEqualTo("John");
	}


	private static ResultSet resultSetWithDuplicateIdColumn() throws Exception {
		// For example, "select * from orders o join customer c on o.customer_id = c.id"
		ResultSet rs = mock();
		ResultSetMetaData rsmd = mock();
		when(rs.getMetaData()).thenReturn(rsmd);
		when(rsmd.getColumnCount()).thenReturn(3);
		when(rsmd.getColumnLabel(1)).thenReturn("id");
		when(rsmd.getColumnLabel(2)).thenReturn("item");
		when(rsmd.getColumnLabel(3)).thenReturn("id");
		// findColumn returns the first matching column
		when(rs.findColumn("id")).thenReturn(1);
		when(rs.findColumn("item")).thenReturn(2);
		when(rs.getLong(1)).thenReturn(1L);
		when(rs.getString(2)).thenReturn("book");
		when(rs.getLong(3)).thenReturn(100L);
		return rs;
	}

	protected void verifyPerson(RecordPerson person) {
		assertThat(person.name()).isEqualTo("Bubba");
		assertThat(person.age()).isEqualTo(22L);
		assertThat(person.birth_date()).usingComparator(Date::compareTo).isEqualTo(new Date(1221222L));
		assertThat(person.balance()).isEqualTo(new BigDecimal("1234.56"));
		verifyPersonViaBeanWrapper(person);
	}

	protected void verifyPerson(FieldPerson person) {
		assertThat(person.name).isEqualTo("Bubba");
		assertThat(person.age).isEqualTo(22L);
		assertThat(person.birth_date).usingComparator(Date::compareTo).isEqualTo(new Date(1221222L));
		assertThat(person.balance).isEqualTo(new BigDecimal("1234.56"));
	}

	protected void verifyPerson(IncompleteFieldPerson person) {
		assertThat(person.name).isEqualTo("Bubba");
		assertThat(person.age).isEqualTo(22L);
		assertThat(person.balance).isEqualTo(new BigDecimal("1234.56"));
	}


	record RecordPerson(String name, long age, Date birth_date, BigDecimal balance) {
	}


	record FirstNameRecord(String firstName) {
	}


	static class FieldPerson {

		String name;
		long age;
		Date birth_date;
		BigDecimal balance;
	}


	static class IncompleteFieldPerson {

		String name;
		long age;
		BigDecimal balance;
	}


	record RecordOrder(long id, String item) {
	}


	static class FinalFieldOrder {

		final long id;
		final String item;

		FinalFieldOrder(long id, String item) {
			this.id = id;
			this.item = item;
		}
	}


	static class ReadOnlyPerson {

		private final String firstName;

		ReadOnlyPerson(String firstName) {
			this.firstName = firstName;
		}

		public String getFirstName() {
			return this.firstName;
		}
	}


	static class ReadOnlyFieldPerson {

		private String firstName;

		public String getFirstName() {
			return this.firstName;
		}
	}

}
