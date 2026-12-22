/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.orm.jpa;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.ParameterMode;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.StoredProcedureQuery;
import jakarta.persistence.TransactionRequiredException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link SharedEntityManagerCreator}.
 *
 * @author Oliver Gierke
 * @author Juergen Hoeller
 */
@ExtendWith(MockitoExtension.class)
class SharedEntityManagerCreatorTests {

	@Test
	void proxyingWorksIfInfoReturnsNullEntityManagerInterface() {
		EntityManagerFactory emf = mock(EntityManagerFactory.class,
				withSettings().extraInterfaces(EntityManagerFactoryInfo.class));
		// EntityManagerFactoryInfo.getEntityManagerInterface returns null
		assertThat(SharedEntityManagerCreator.createSharedEntityManager(emf)).isNotNull();
	}

	@Test
	void transactionRequiredExceptionOnJoinTransaction() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(
				em::joinTransaction);
	}

	@Test
	void transactionRequiredExceptionOnFlush() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(
				em::flush);
	}

	@Test
	void transactionRequiredExceptionOnPersist() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(() ->
				em.persist(new Object()));
	}

	@Test
	void transactionRequiredExceptionOnMerge() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(() ->
				em.merge(new Object()));
	}

	@Test
	void transactionRequiredExceptionOnRemove() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(() ->
				em.remove(new Object()));
	}

	@Test
	void transactionRequiredExceptionOnRefresh() {
		EntityManagerFactory emf = mock();
		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		assertThatExceptionOfType(TransactionRequiredException.class).isThrownBy(() ->
				em.refresh(new Object()));
	}

	@Test
	void deferredQueryWithUpdate() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		Query targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createQuery("x")).willReturn(targetQuery);
		given((Query) targetQuery.unwrap(targetQuery.getClass())).willReturn(targetQuery);

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		Query query = em.createQuery("x");
		assertThat((Query) query.unwrap(null)).isSameAs(targetQuery);
		assertThat((Query) query.unwrap(targetQuery.getClass())).isSameAs(targetQuery);
		assertThat(query.unwrap(Query.class)).isSameAs(query);
		query.executeUpdate();

		verify(targetQuery).executeUpdate();
		verify(targetEm).close();
	}

	@Test
	void deferredQueryWithSingleResult() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		Query targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createQuery("x")).willReturn(targetQuery);
		given((Query) targetQuery.unwrap(targetQuery.getClass())).willReturn(targetQuery);

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		Query query = em.createQuery("x");
		assertThat((Query) query.unwrap(null)).isSameAs(targetQuery);
		assertThat((Query) query.unwrap(targetQuery.getClass())).isSameAs(targetQuery);
		assertThat(query.unwrap(Query.class)).isSameAs(query);
		query.getSingleResult();

		verify(targetQuery).getSingleResult();
		verify(targetEm).close();
	}

	@Test
	void deferredQueryWithResultList() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		Query targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createQuery("x")).willReturn(targetQuery);
		given((Query) targetQuery.unwrap(targetQuery.getClass())).willReturn(targetQuery);

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		Query query = em.createQuery("x");
		assertThat((Query) query.unwrap(null)).isSameAs(targetQuery);
		assertThat((Query) query.unwrap(targetQuery.getClass())).isSameAs(targetQuery);
		assertThat(query.unwrap(Query.class)).isSameAs(query);
		query.getResultList();

		verify(targetQuery).getResultList();
		verify(targetEm).close();
	}

	@Test
	void deferredQueryWithResultStream() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		Query targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createQuery("x")).willReturn(targetQuery);
		given((Query) targetQuery.unwrap(targetQuery.getClass())).willReturn(targetQuery);

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		Query query = em.createQuery("x");
		assertThat((Query) query.unwrap(null)).isSameAs(targetQuery);
		assertThat((Query) query.unwrap(targetQuery.getClass())).isSameAs(targetQuery);
		assertThat(query.unwrap(Query.class)).isSameAs(query);
		query.getResultStream();

		verify(targetQuery).getResultStream();
		verify(targetEm).close();
	}

	@Test
	void deferredStoredProcedureQueryWithIndexedParameters() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		StoredProcedureQuery targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createStoredProcedureQuery("x")).willReturn(targetQuery);
		willReturn("y").given(targetQuery).getOutputParameterValue(0);
		willReturn("z").given(targetQuery).getOutputParameterValue(2);

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		StoredProcedureQuery spq = em.createStoredProcedureQuery("x");
		spq.registerStoredProcedureParameter(0, String.class, ParameterMode.OUT);
		spq.registerStoredProcedureParameter(1, Number.class, ParameterMode.IN);
		spq.registerStoredProcedureParameter(2, Object.class, ParameterMode.INOUT);
		spq.execute();
		assertThat(spq.getOutputParameterValue(0)).isEqualTo("y");
		assertThatIllegalArgumentException().isThrownBy(() -> spq.getOutputParameterValue(1));
		assertThat(spq.getOutputParameterValue(2)).isEqualTo("z");

		verify(targetQuery).registerStoredProcedureParameter(0, String.class, ParameterMode.OUT);
		verify(targetQuery).registerStoredProcedureParameter(1, Number.class, ParameterMode.IN);
		verify(targetQuery).registerStoredProcedureParameter(2, Object.class, ParameterMode.INOUT);
		verify(targetQuery).execute();
		verify(targetEm).close();
		verifyNoMoreInteractions(targetQuery);
		verifyNoMoreInteractions(targetEm);
	}

	@Test
	void deferredStoredProcedureQueryWithIndexedParametersNotCompleted() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		StoredProcedureQuery targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createStoredProcedureQuery("x")).willReturn(targetQuery);
		given(targetQuery.execute()).willThrow(new PersistenceException());

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		StoredProcedureQuery spq = em.createStoredProcedureQuery("x");
		spq.registerStoredProcedureParameter(0, String.class, ParameterMode.OUT);
		spq.registerStoredProcedureParameter(1, Number.class, ParameterMode.IN);
		spq.registerStoredProcedureParameter(2, Object.class, ParameterMode.INOUT);
		assertThatExceptionOfType(PersistenceException.class).isThrownBy(spq::execute);
		assertThat(spq.getOutputParameterValue(0)).isNull();
		assertThatIllegalArgumentException().isThrownBy(() -> spq.getOutputParameterValue(1));
		assertThat(spq.getOutputParameterValue(2)).isNull();

		verify(targetQuery).registerStoredProcedureParameter(0, String.class, ParameterMode.OUT);
		verify(targetQuery).registerStoredProcedureParameter(1, Number.class, ParameterMode.IN);
		verify(targetQuery).registerStoredProcedureParameter(2, Object.class, ParameterMode.INOUT);
		verify(targetQuery).execute();
		verify(targetEm).close();
		verifyNoMoreInteractions(targetQuery);
		verifyNoMoreInteractions(targetEm);
	}

	@Test
	void deferredStoredProcedureQueryWithNamedParameters() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		StoredProcedureQuery targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createStoredProcedureQuery("x")).willReturn(targetQuery);
		willReturn("y").given(targetQuery).getOutputParameterValue("a");
		willReturn("z").given(targetQuery).getOutputParameterValue("c");

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		StoredProcedureQuery spq = em.createStoredProcedureQuery("x");
		spq.registerStoredProcedureParameter("a", String.class, ParameterMode.OUT);
		spq.registerStoredProcedureParameter("b", Number.class, ParameterMode.IN);
		spq.registerStoredProcedureParameter("c", Object.class, ParameterMode.INOUT);
		spq.execute();
		assertThat(spq.getOutputParameterValue("a")).isEqualTo("y");
		assertThatIllegalArgumentException().isThrownBy(() -> spq.getOutputParameterValue("b"));
		assertThat(spq.getOutputParameterValue("c")).isEqualTo("z");

		verify(targetQuery).registerStoredProcedureParameter("a", String.class, ParameterMode.OUT);
		verify(targetQuery).registerStoredProcedureParameter("b", Number.class, ParameterMode.IN);
		verify(targetQuery).registerStoredProcedureParameter("c", Object.class, ParameterMode.INOUT);
		verify(targetQuery).execute();
		verify(targetEm).close();
		verifyNoMoreInteractions(targetQuery);
		verifyNoMoreInteractions(targetEm);
	}

	@Test
	void deferredStoredProcedureQueryWithNamedParametersNotCompleted() {
		EntityManagerFactory emf = mock();
		EntityManager targetEm = mock();
		StoredProcedureQuery targetQuery = mock();
		given(emf.createEntityManager()).willReturn(targetEm);
		given(targetEm.createStoredProcedureQuery("x")).willReturn(targetQuery);
		given(targetQuery.execute()).willThrow(new PersistenceException());

		EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
		StoredProcedureQuery spq = em.createStoredProcedureQuery("x");
		spq.registerStoredProcedureParameter("a", String.class, ParameterMode.OUT);
		spq.registerStoredProcedureParameter("b", Number.class, ParameterMode.IN);
		spq.registerStoredProcedureParameter("c", Object.class, ParameterMode.INOUT);
		assertThatExceptionOfType(PersistenceException.class).isThrownBy(spq::execute);
		assertThat(spq.getOutputParameterValue("a")).isNull();
		assertThatIllegalArgumentException().isThrownBy(() -> spq.getOutputParameterValue("b"));
		assertThat(spq.getOutputParameterValue("c")).isNull();

		verify(targetQuery).registerStoredProcedureParameter("a", String.class, ParameterMode.OUT);
		verify(targetQuery).registerStoredProcedureParameter("b", Number.class, ParameterMode.IN);
		verify(targetQuery).registerStoredProcedureParameter("c", Object.class, ParameterMode.INOUT);
		verify(targetQuery).execute();
		verify(targetEm).close();
		verifyNoMoreInteractions(targetQuery);
		verifyNoMoreInteractions(targetEm);
	}

}
