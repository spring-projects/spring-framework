/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.resilience;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import org.springframework.aop.config.AopConfigUtils;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.interceptor.ConcurrencyThrottleInterceptor;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.testfixture.env.MockPropertySource;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.resilience.annotation.ConcurrencyLimitBeanPostProcessor;
import org.springframework.resilience.annotation.EnableResilientMethods;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.springframework.resilience.annotation.ConcurrencyLimit.ThrottlePolicy.REJECT;

/**
 * @author Juergen Hoeller
 * @author Hyunsang Han
 * @author Sam Brannen
 * @since 7.0
 */
class ConcurrencyLimitTests {

	@Test
	void withSimpleInterceptor() {
		NonAnnotatedBean target = new NonAnnotatedBean();
		ProxyFactory pf = new ProxyFactory();
		pf.setTarget(target);
		pf.addAdvice(new ConcurrencyThrottleInterceptor(2));
		NonAnnotatedBean proxy = (NonAnnotatedBean) pf.getProxy();

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(10);
	}

	@Test
	void withPostProcessorForMethod() {
		AnnotatedMethodBean proxy = createProxy(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(10);
	}

	@Test
	void withPostProcessorForMethodWithInterface() {
		AnnotatedInterface proxy = createProxy(AnnotatedMethodBeanWithInterface.class, AnnotatedInterface.class, false);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test
	void withPostProcessorForMethodWithInterfaceAndDefaultTargetClass() {
		AnnotatedInterface proxy = createProxy(AnnotatedMethodBeanWithInterface.class, AnnotatedInterface.class, true);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test  // gh-37611
	void withPostProcessorForMethodWithPlainInterface() {
		PlainInterface proxy = createProxy(AnnotatedMethodBeanWithPlainInterface.class, PlainInterface.class, false);
		AnnotatedMethodBeanWithPlainInterface target = (AnnotatedMethodBeanWithPlainInterface) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test  // gh-37611
	void withPostProcessorForMethodWithPlainInterfaceAndDefaultTargetClass() {
		PlainInterface proxy = createProxy(AnnotatedMethodBeanWithPlainInterface.class, PlainInterface.class, true);
		AnnotatedMethodBeanWithPlainInterface target = (AnnotatedMethodBeanWithPlainInterface) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test
	void withPostProcessorForMethodWithUnboundedConcurrency() {
		AnnotatedMethodBean proxy = createProxy(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::unboundedConcurrency));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(10);
	}

	@Test
	void withPostProcessorForMethodWithRejection() throws Exception {
		if (ForkJoinPool.getCommonPoolParallelism() < 4) {
			return;  // not enough concurrency possible
		}

		AnnotatedMethodBean proxy = createProxy(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 2; i++) {
			futures.add(CompletableFuture.runAsync(proxy::rejectingOperation));
		}
		assertThat(target.started.await(5, TimeUnit.SECONDS)).isTrue();
		List<CompletableFuture<?>> rejected = new ArrayList<>(2);
		for (int i = 2; i < 4; i++) {
			rejected.add(CompletableFuture.runAsync(() ->
					assertThatExceptionOfType(InvocationRejectedException.class).isThrownBy(proxy::rejectingOperation)
							.withMessageContaining(AnnotatedMethodBean.class.getName() + ".rejectingOperation")
							.extracting(InvocationRejectedException::getTarget).isSameAs(proxy)));
		}
		try {
			CompletableFuture.allOf(rejected.toArray(new CompletableFuture[0])).join();
		}
		finally {
			target.release.countDown();
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(2);
	}

	@Test
	void withPostProcessorForMethodWithShortAccessTimeout() throws Exception {
		if (ForkJoinPool.getCommonPoolParallelism() < 4) {
			return;  // not enough concurrency possible
		}

		AnnotatedMethodBean proxy = createProxy(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 2; i++) {
			futures.add(CompletableFuture.runAsync(proxy::shortAccessTimeoutOperation));
		}
		assertThat(target.started.await(5, TimeUnit.SECONDS)).isTrue();
		List<CompletableFuture<?>> rejected = new ArrayList<>(2);
		for (int i = 2; i < 4; i++) {
			rejected.add(CompletableFuture.runAsync(() ->
					assertThatExceptionOfType(InvocationRejectedException.class).isThrownBy(proxy::shortAccessTimeoutOperation)
							.withMessageContaining(AnnotatedMethodBean.class.getName() + ".shortAccessTimeoutOperation")
							.extracting(InvocationRejectedException::getTarget).isSameAs(proxy)));
		}
		try {
			CompletableFuture.allOf(rejected.toArray(new CompletableFuture[0])).join();
		}
		finally {
			target.release.countDown();
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(2);
	}

	@Test
	void withPostProcessorForMethodWithLongAccessTimeout() throws Exception {
		if (ForkJoinPool.getCommonPoolParallelism() < 4) {
			return;  // not enough concurrency possible
		}

		AnnotatedMethodBean proxy = createProxy(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 2; i++) {
			futures.add(CompletableFuture.runAsync(proxy::longAccessTimeoutOperation));
		}
		Thread.sleep(50);
		for (int i = 2; i < 4; i++) {
			futures.add(CompletableFuture.runAsync(proxy::longAccessTimeoutOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		assertThat(target.counter).hasValue(4);
	}

	@Test
	void withPostProcessorForClass() {
		AnnotatedClassBean proxy = createProxy(AnnotatedClassBean.class);
		AnnotatedClassBean target = (AnnotatedClassBean) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(30);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::otherOperation));
		}
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::overrideOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test
	void withPostProcessorForClassWithRejection() throws Exception {
		if (ForkJoinPool.getCommonPoolParallelism() < 4) {
			return;  // not enough concurrency possible
		}

		AnnotatedClassBeanWithRejection proxy = createProxy(AnnotatedClassBeanWithRejection.class);
		AnnotatedClassBeanWithRejection target = (AnnotatedClassBeanWithRejection) AopProxyUtils.getSingletonTarget(proxy);

		List<CompletableFuture<?>> futures = new ArrayList<>(30);
		futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		futures.add(CompletableFuture.runAsync(proxy::otherOperation));
		assertThat(target.started.await(5, TimeUnit.SECONDS)).isTrue();
		List<CompletableFuture<?>> rejected = new ArrayList<>(2);
		rejected.add(CompletableFuture.runAsync(() ->
				assertThatExceptionOfType(InvocationRejectedException.class).isThrownBy(proxy::concurrentOperation)
						.withMessageContaining(AnnotatedClassBeanWithRejection.class.getName())
						.extracting(InvocationRejectedException::getTarget).isSameAs(proxy)));
		rejected.add(CompletableFuture.runAsync(() ->
				assertThatExceptionOfType(InvocationRejectedException.class).isThrownBy(proxy::otherOperation)
						.withMessageContaining(AnnotatedClassBeanWithRejection.class.getName())
						.extracting(InvocationRejectedException::getTarget).isSameAs(proxy)));
		for (int i = 0; i < 4; i++) {
			futures.add(CompletableFuture.runAsync(proxy::overrideOperation));
		}
		try {
			CompletableFuture.allOf(rejected.toArray(new CompletableFuture[0])).join();
		}
		finally {
			target.release.countDown();
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
	}

	@Test
	void withPlaceholderResolution() {
		MockPropertySource mockPropertySource = new MockPropertySource("test").withProperty("test.concurrency.limit", "3");
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		ctx.getEnvironment().getPropertySources().addFirst(mockPropertySource);
		ctx.register(PlaceholderTestConfig.class, PlaceholderBean.class);
		ctx.refresh();

		PlaceholderBean proxy = ctx.getBean(PlaceholderBean.class);
		PlaceholderBean target = (PlaceholderBean) AopProxyUtils.getSingletonTarget(proxy);

		// Test with limit=3 from MockPropertySource
		List<CompletableFuture<?>> futures = new ArrayList<>(10);
		for (int i = 0; i < 10; i++) {
			futures.add(CompletableFuture.runAsync(proxy::concurrentOperation));
		}
		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
		assertThat(target.current).hasValue(0);
		ctx.close();
	}

	@Test
	void configurationErrors() {
		ConfigurationErrorsBean proxy = createProxy(ConfigurationErrorsBean.class);

		assertThatIllegalStateException()
				.isThrownBy(proxy::emptyDeclaration)
				.withMessageMatching("@.+?ConcurrencyLimit(.+?) must be configured with a valid limit")
				.withMessageContaining("\"\"")
				.withMessageContaining(String.valueOf(Integer.MIN_VALUE));

		assertThatIllegalStateException()
				.isThrownBy(proxy::negative42Int)
				.withMessageMatching("@.+?ConcurrencyLimit(.+?) must be configured with a valid limit")
				.withMessageContaining("-42");

		assertThatIllegalStateException()
				.isThrownBy(proxy::negative42String)
				.withMessageMatching("@.+?ConcurrencyLimit(.+?) must be configured with a valid limit")
				.withMessageContaining("-42");

		assertThatExceptionOfType(NumberFormatException.class)
				.isThrownBy(proxy::alphanumericString)
				.withMessageContaining("B2");
	}


	private static <T> T createProxy(Class<T> beanClass) {
		return createProxy(beanClass, beanClass, true);
	}

	private static <T> T createProxy(Class<?> beanClass, Class<T> exposedClass, boolean proxyTargetClass) {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		if (exposedClass.isInterface() && proxyTargetClass) {
			AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(bf);
		}
		bf.registerBeanDefinition("bean", new RootBeanDefinition(beanClass));
		ConcurrencyLimitBeanPostProcessor bpp = new ConcurrencyLimitBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		T proxy = bf.getBean(exposedClass);
		assertThat(proxyTargetClass ? AopUtils.isCglibProxy(proxy) : AopUtils.isJdkDynamicProxy(proxy)).isTrue();
		return proxy;
	}


	static class NonAnnotatedBean {

		final AtomicInteger current = new AtomicInteger();

		final AtomicInteger counter = new AtomicInteger();

		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(10);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}
	}


	static class AnnotatedMethodBean {

		final AtomicInteger current = new AtomicInteger();

		final CountDownLatch started = new CountDownLatch(2);

		final CountDownLatch release = new CountDownLatch(1);

		final AtomicInteger counter = new AtomicInteger();

		@ConcurrencyLimit(2)
		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}

		@ConcurrencyLimit(limit = -1)
		public void unboundedConcurrency() {
			current.incrementAndGet();
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}

		@ConcurrencyLimit(limit = 2, policy = REJECT)
		public void rejectingOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			started.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}

		@ConcurrencyLimit(limit = 2, accessTimeout = "10ms")
		public void shortAccessTimeoutOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			started.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}

		@ConcurrencyLimit(limit = 2, accessTimeout = "1s")
		public void longAccessTimeoutOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
			counter.incrementAndGet();
		}
	}


	static class AnnotatedMethodBeanWithInterface implements AnnotatedInterface {

		final AtomicInteger current = new AtomicInteger();

		@Override
		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}
	}


	interface AnnotatedInterface {

		@ConcurrencyLimit(2)
		void concurrentOperation();
	}


	static class AnnotatedMethodBeanWithPlainInterface implements PlainInterface {

		final AtomicInteger current = new AtomicInteger();

		@Override
		@ConcurrencyLimit(2)
		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}
	}


	interface PlainInterface {

		void concurrentOperation();
	}


	@ConcurrencyLimit(2)
	static class AnnotatedClassBean {

		final AtomicInteger current = new AtomicInteger();

		final AtomicInteger currentOverride = new AtomicInteger();

		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}

		public void otherOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}

		@ConcurrencyLimit(limit = 1)
		public void overrideOperation() {
			if (currentOverride.incrementAndGet() > 1) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			currentOverride.decrementAndGet();
		}
	}


	@ConcurrencyLimit(limit = 2, policy = REJECT)
	static class AnnotatedClassBeanWithRejection {

		final AtomicInteger current = new AtomicInteger();

		final CountDownLatch started = new CountDownLatch(2);

		final CountDownLatch release = new CountDownLatch(1);

		final AtomicInteger currentOverride = new AtomicInteger();

		public void concurrentOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			started.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}

		public void otherOperation() {
			if (current.incrementAndGet() > 2) {
				throw new IllegalStateException();
			}
			started.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}

		@ConcurrencyLimit(limit = 1)
		public void overrideOperation() {
			if (currentOverride.incrementAndGet() > 1) {
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			currentOverride.decrementAndGet();
		}
	}


	@EnableResilientMethods
	static class PlaceholderTestConfig {
	}


	static class PlaceholderBean {

		final AtomicInteger current = new AtomicInteger();

		@ConcurrencyLimit(limitString = "${test.concurrency.limit}")
		public void concurrentOperation() {
			if (current.incrementAndGet() > 3) {  // Assumes test.concurrency.limit=3
				throw new IllegalStateException();
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			current.decrementAndGet();
		}
	}


	static class ConfigurationErrorsBean {

		@ConcurrencyLimit
		public void emptyDeclaration() {
		}

		@ConcurrencyLimit(-42)
		public void negative42Int() {
		}

		@ConcurrencyLimit(limitString = "-42")
		public void negative42String() {
		}

		@ConcurrencyLimit(limitString = "B2")
		public void alphanumericString() {
		}
	}

}
