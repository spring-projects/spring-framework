/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans.factory.support;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.config.SmartInstantiationAwareBeanPostProcessor;
import org.springframework.core.OverridingClassLoader;
import org.springframework.util.ReflectionUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * Tests for primary bean detection when a dependency is resolved by name in
 * {@link DefaultListableBeanFactory}, with the predicted types of primary beans
 * that are not instantiated yet cached for a frozen configuration.
 *
 * <p>Each test expects the same result as without caching.
 *
 * @author Eric Gross
 */
class PrimaryConflictResolutionTests {

	private static final long STEP_SECONDS = 20;


	@Test
	void primaryWinsOverNameMatch() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", primary(new RootBeanDefinition(ServiceImpl.class)));
		bf.freezeConfiguration();

		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void primaryTypePredictedOnceWithFrozenConfiguration(boolean freeze) {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		AtomicInteger predictions = new AtomicInteger();
		bf.addBeanPostProcessor(new SmartInstantiationAwareBeanPostProcessor() {
			@Override
			public @Nullable Class<?> predictBeanType(Class<?> beanClass, String beanName) {
				if (beanName.equals("primaryService")) {
					predictions.incrementAndGet();
				}
				return null;
			}
		});
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", servicePrimary(BeanDefinition.SCOPE_SINGLETON));
		if (freeze) {
			bf.freezeConfiguration();
		}

		// Declared as Service: not a candidate for an Auditable before instantiation
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");
		int afterFirst = predictions.get();
		assertThat(afterFirst).isPositive();
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");
		if (freeze) {
			assertThat(predictions.get()).isEqualTo(afterFirst);
		}
		else {
			assertThat(predictions.get()).isGreaterThan(afterFirst);
		}

		bf.getBean("primaryService");
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void primaryTypeNotCachedWithTempClassLoader() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", primary(new RootBeanDefinition(ServiceImpl.class.getName())));
		// Loads its own copies of ServiceImpl and its interfaces: not an Auditable here
		bf.setTempClassLoader(new OverridingClassLoader(getClass().getClassLoader()) {
			@Override
			protected boolean isEligibleForOverriding(String className) {
				return className.startsWith(PrimaryConflictResolutionTests.class.getName() + "$");
			}
		});
		bf.freezeConfiguration();
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");

		bf.setTempClassLoader(null);
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void primaryFactoryBeanWithObjectTypeKnownOnlyAfterInstantiation() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		RootBeanDefinition rbd = primary(new RootBeanDefinition(LateTypedFactoryBean.class));
		rbd.getPropertyValues().add("ready", true);
		bf.registerBeanDefinition("primaryFactory", rbd);
		bf.freezeConfiguration();

		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void manualFactoryBeanSingletonForPrimaryDefinition() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryFactory", primary(new RootBeanDefinition(Object.class)));
		// Its object type is not known yet, so the primary bean type stays unresolved
		LateTypedFactoryBean factory = new LateTypedFactoryBean();
		bf.registerSingleton("primaryFactory", factory);
		bf.freezeConfiguration();
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");

		// Matched against the object type of the instance, not the bean definition
		factory.setReady(true);
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void primaryPrototypeWithBroaderDeclaredType() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", servicePrimary(BeanDefinition.SCOPE_PROTOTYPE));
		bf.freezeConfiguration();

		assertThat(resolveAuditable(bf)).isEqualTo("auditor");
		// Creating a prototype instance resolves the target type of the definition
		assertThat(bf.getBean("primaryService")).isInstanceOf(ServiceImpl.class);
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void primaryReplacedAfterResolution() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		registerAuditor(bf);
		RootBeanDefinition unrelated = primary(new RootBeanDefinition(String.class, () -> "unrelated"));
		bf.registerBeanDefinition("primaryService", unrelated);
		bf.freezeConfiguration();
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");

		bf.removeBeanDefinition("primaryService");
		bf.registerBeanDefinition("primaryService", primary(new RootBeanDefinition(ServiceImpl.class)));
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	void primaryResolvedBetweenCreationAndRegistration() {
		AtomicReference<String> beforeRegistration = new AtomicReference<>();
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory() {
			@Override
			protected void addSingleton(String beanName, Object singletonObject) {
				if (beanName.equals("primaryService") && beforeRegistration.get() == null) {
					beforeRegistration.set("pending");
					beforeRegistration.set(resolveAuditable(this));
				}
				if (!containsSingleton(beanName)) {
					super.addSingleton(beanName, singletonObject);
				}
			}
		};
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", servicePrimary(BeanDefinition.SCOPE_SINGLETON));
		bf.freezeConfiguration();

		// Predicted from the declared factory method return type before creation
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");
		bf.getBean("primaryService");
		// Predicted from the resolved target type after creation, before registration
		assertThat(beforeRegistration.get()).isEqualTo("serviceImpl");
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	@Test
	@Timeout(60)
	void primaryInCreationOnAnotherThread() throws Exception {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		CountDownLatch instantiated = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", servicePrimary(BeanDefinition.SCOPE_SINGLETON));
		bf.addBeanPostProcessor(new BeanPostProcessor() {
			@Override
			public Object postProcessBeforeInitialization(Object bean, String beanName) {
				if (beanName.equals("primaryService")) {
					instantiated.countDown();
					awaitQuietly(release);
				}
				return bean;
			}
		});
		bf.freezeConfiguration();
		assertThat(resolveAuditable(bf)).isEqualTo("auditor");

		Thread creator = new Thread(() -> bf.getBean("primaryService"), "creator");
		FutureTask<String> resolution = new FutureTask<>(() -> resolveAuditable(bf));
		Thread resolver = new Thread(resolution, "resolver");
		try {
			creator.start();
			assertThat(instantiated.await(STEP_SECONDS, TimeUnit.SECONDS)).isTrue();

			// The primary bean in creation on another thread has its target type resolved:
			// it is a candidate, so it wins over the name match once created
			resolver.start();
			awaitDoneOrWaiting(resolution, resolver);
			release.countDown();
			assertThat(resolution.get(STEP_SECONDS, TimeUnit.SECONDS)).isEqualTo("serviceImpl");
		}
		finally {
			release.countDown();
			creator.join(TimeUnit.SECONDS.toMillis(STEP_SECONDS));
		}
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}


	@Test
	@Timeout(60)
	void primaryPredictionOverlappingFailedCreationIsNotCached() throws Exception {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		CountDownLatch predicted = new CountDownLatch(1);
		CountDownLatch creationFailed = new CountDownLatch(1);
		AtomicInteger initAttempts = new AtomicInteger();
		AtomicInteger resolverPredictions = new AtomicInteger();
		bf.addBeanPostProcessor(new SmartInstantiationAwareBeanPostProcessor() {
			@Override
			public @Nullable Class<?> predictBeanType(Class<?> beanClass, String beanName) {
				// Pause the resolver in its second prediction (the first one is the FactoryBean
				// check), once it has predicted the type to cache, before it caches it
				if (beanName.equals("primaryService") && Thread.currentThread().getName().equals("resolver") &&
						resolverPredictions.incrementAndGet() == 2) {
					predicted.countDown();
					awaitQuietly(creationFailed);
				}
				return null;
			}
			@Override
			public Object postProcessBeforeInitialization(Object bean, String beanName) {
				if (beanName.equals("primaryService") && initAttempts.getAndIncrement() == 0) {
					throw new IllegalStateException("first creation fails");
				}
				return bean;
			}
		});
		registerAuditor(bf);
		bf.registerBeanDefinition("primaryService", servicePrimary(BeanDefinition.SCOPE_SINGLETON));
		bf.freezeConfiguration();

		FutureTask<String> resolution = new FutureTask<>(() -> resolveAuditable(bf));
		Thread resolver = new Thread(resolution, "resolver");
		try {
			resolver.start();
			assertThat(predicted.await(STEP_SECONDS, TimeUnit.SECONDS)).isTrue();
			// Resolves the target type of the primary bean, then fails
			assertThatExceptionOfType(BeanCreationException.class).isThrownBy(() -> bf.getBean("primaryService"));
		}
		finally {
			creationFailed.countDown();
		}
		// Predicted from the declared factory method return type before the creation
		assertThat(resolution.get(STEP_SECONDS, TimeUnit.SECONDS)).isEqualTo("auditor");
		// Predicted again, from the resolved target type
		assertThat(resolveAuditable(bf)).isEqualTo("serviceImpl");
	}

	private static RootBeanDefinition primary(RootBeanDefinition rbd) {
		rbd.setPrimary(true);
		return rbd;
	}

	private static void registerAuditor(DefaultListableBeanFactory bf) {
		bf.registerBeanDefinition("auditor", new RootBeanDefinition(AuditorImpl.class));
	}

	/**
	 * A primary bean declared as a {@link Service} through its factory method,
	 * creating a {@link ServiceImpl} which is also an {@link Auditable}.
	 */
	private static RootBeanDefinition servicePrimary(String scope) {
		RootBeanDefinition rbd = primary(new RootBeanDefinition(Factories.class));
		rbd.setUniqueFactoryMethodName("createService");
		rbd.setScope(scope);
		return rbd;
	}

	/**
	 * Resolve an {@code Auditable} dependency named "auditor", returning the name of
	 * the injected bean, or the simple name of an exception thrown.
	 */
	private static String resolveAuditable(DefaultListableBeanFactory bf) {
		Field field = ReflectionUtils.findField(AuditHolder.class, "auditor");
		DependencyDescriptor descriptor = new DependencyDescriptor(field, true);
		try {
			Object result = bf.resolveDependency(descriptor, "requestingBean");
			return (result instanceof Auditable auditable ? auditable.name() : result.getClass().getSimpleName());
		}
		catch (RuntimeException ex) {
			return ex.getClass().getSimpleName();
		}
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(STEP_SECONDS, TimeUnit.SECONDS);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Wait until the given task is done or its thread is waiting (for the bean in
	 * creation on another thread), so that it has made its resolution decision.
	 */
	private static void awaitDoneOrWaiting(FutureTask<?> task, Thread thread) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STEP_SECONDS);
		while (!task.isDone() && thread.getState() != Thread.State.WAITING &&
				thread.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
			Thread.sleep(10);
		}
	}


	@SuppressWarnings("unused")
	private static class AuditHolder {

		Auditable auditor;
	}


	interface Service {
	}


	interface Auditable {

		String name();
	}


	static class ServiceImpl implements Service, Auditable {

		@Override
		public String name() {
			return "serviceImpl";
		}
	}


	static class AuditorImpl implements Auditable {

		@Override
		public String name() {
			return "auditor";
		}
	}


	static class Factories {

		static Service createService() {
			return new ServiceImpl();
		}
	}


	/**
	 * Declares {@code FactoryBean<Object>}, so that its object type is only known
	 * once it has been instantiated and is "ready".
	 */
	static class LateTypedFactoryBean implements FactoryBean<Object> {

		private boolean ready;

		public void setReady(boolean ready) {
			this.ready = ready;
		}

		@Override
		public Object getObject() {
			return new ServiceImpl();
		}

		@Override
		public @Nullable Class<?> getObjectType() {
			return (this.ready ? ServiceImpl.class : null);
		}
	}

}
