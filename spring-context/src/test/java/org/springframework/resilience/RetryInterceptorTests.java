/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.resilience;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.MalformedInputException;
import java.nio.file.AccessDeniedException;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import kotlinx.coroutines.CompletableDeferred;
import kotlinx.coroutines.CompletableDeferredKt;
import kotlinx.coroutines.Deferred;
import kotlinx.coroutines.Job;
import org.aopalliance.intercept.MethodInterceptor;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.aop.config.AopConfigUtils;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.framework.autoproxy.AutoProxyUtils;
import org.springframework.aop.interceptor.SimpleTraceInterceptor;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.retry.RetryException;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.resilience.annotation.RetryAnnotationBeanPostProcessor;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.resilience.retry.MethodRetrySpec;
import org.springframework.resilience.retry.SimpleRetryInterceptor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatRuntimeException;

/**
 * @author Juergen Hoeller
 * @author Sam Brannen
 * @author Juhwan Lee
 * @author Sunmok You
 * @since 7.0
 */
class RetryInterceptorTests {

	@Test
	void withSimpleInterceptor() {
		NonAnnotatedBean target = new NonAnnotatedBean();
		ProxyFactory pf = new ProxyFactory();
		pf.setTarget(target);
		pf.addAdvice(new SimpleRetryInterceptor(
				new MethodRetrySpec((m, t) -> true, 5, Duration.ofMillis(10))));
		pf.addAdvice(new SimpleTraceInterceptor());
		PlainInterface proxy = (PlainInterface) pf.getProxy();

		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withSimpleInterceptorAndNoTarget() {
		NonAnnotatedBean target = new NonAnnotatedBean();
		ProxyFactory pf = new ProxyFactory();
		pf.addAdvice(new SimpleRetryInterceptor(
				new MethodRetrySpec((m, t) -> true, 5, Duration.ofMillis(10))));
		pf.addAdvice(new SimpleTraceInterceptor());
		pf.addAdvice((MethodInterceptor) invocation -> {
			try {
				return invocation.getMethod().invoke(target, invocation.getArguments());
			}
			catch (InvocationTargetException ex) {
				throw ex.getTargetException();
			}
		});
		pf.addInterface(PlainInterface.class);
		PlainInterface proxy = (PlainInterface) pf.getProxy();

		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForMethod() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(AnnotatedMethodBean.class);
		AnnotatedMethodBean proxy = bf.getBean(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForMethodWithTimeUnit() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(TimeUnitAnnotatedBean.class);
		TimeUnitAnnotatedBean proxy = bf.getBean(TimeUnitAnnotatedBean.class);

		assertThat(proxy.secondsOperation()).isEqualTo("seconds");
		assertThat(proxy.minutesOperation()).isEqualTo("minutes");
		assertThat(proxy.explicitMaxDelayOperation()).isEqualTo("explicit");
	}

	@Test
	void withPostProcessorForMethodWithInterface() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(AnnotatedMethodBeanWithInterface.class);
		AnnotatedInterface proxy = bf.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isJdkDynamicProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForMethodWithInterfaceAndDefaultTargetClass() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(bf);
		bf.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedMethodBeanWithInterface.class));
		RetryAnnotationBeanPostProcessor bpp = new RetryAnnotationBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		AnnotatedInterface proxy = bf.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForMethodWithInterfaceAndPreserveTargetClass() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		RootBeanDefinition bd = new RootBeanDefinition(AnnotatedMethodBeanWithInterface.class);
		bd.setAttribute(AutoProxyUtils.PRESERVE_TARGET_CLASS_ATTRIBUTE, Boolean.TRUE);
		bf.registerBeanDefinition("bean", bd);
		RetryAnnotationBeanPostProcessor bpp = new RetryAnnotationBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		AnnotatedInterface proxy = bf.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForMethodWithInterfaceAndExposeInterfaces() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(bf);
		RootBeanDefinition bd = new RootBeanDefinition(AnnotatedMethodBeanWithInterface.class);
		bd.setAttribute(AutoProxyUtils.EXPOSED_INTERFACES_ATTRIBUTE, AutoProxyUtils.ALL_INTERFACES_ATTRIBUTE_VALUE);
		bf.registerBeanDefinition("bean", bd);
		RetryAnnotationBeanPostProcessor bpp = new RetryAnnotationBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		AnnotatedInterface proxy = bf.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isJdkDynamicProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test  // gh-37611
	void withPostProcessorForMethodWithPlainInterface() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(AnnotatedMethodBeanWithPlainInterface.class);
		PlainInterface proxy = bf.getBean(PlainInterface.class);
		AnnotatedMethodBeanWithPlainInterface target = (AnnotatedMethodBeanWithPlainInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isJdkDynamicProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test  // gh-37611
	void withPostProcessorForMethodWithPlainInterfaceAndDefaultTargetClass() {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(bf);
		bf.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedMethodBeanWithPlainInterface.class));
		RetryAnnotationBeanPostProcessor bpp = new RetryAnnotationBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		PlainInterface proxy = bf.getBean(PlainInterface.class);
		AnnotatedMethodBeanWithPlainInterface target = (AnnotatedMethodBeanWithPlainInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForClass() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(AnnotatedClassBean.class);
		AnnotatedClassBean proxy = bf.getBean(AnnotatedClassBean.class);
		AnnotatedClassBean target = (AnnotatedClassBean) AopProxyUtils.getSingletonTarget(proxy);

		// 3 = 1 initial invocation + 2 retry attempts
		// Not 3 retry attempts, because RejectMalformedInputException3Predicate rejects
		// a retry if the last exception was a MalformedInputException with message "3".
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessageContaining("3");
		assertThat(target.counter).isEqualTo(3);
		// 7 = 3 + 1 initial invocation + 3 retry attempts
		assertThatRuntimeException()
				.isThrownBy(proxy::retryOperationWithNestedException)
				.havingCause()
					.isExactlyInstanceOf(IOException.class)
					.withMessage("7");
		assertThat(target.counter).isEqualTo(7);
		assertThatIOException().isThrownBy(proxy::otherOperation);
		assertThat(target.counter).isEqualTo(8);
		assertThatIOException().isThrownBy(proxy::overrideOperation);
		assertThat(target.counter).isEqualTo(10);
	}

	@Test
	void withPostProcessorForClassWithStrings() {
		Properties props = new Properties();
		props.setProperty("delay", "10");
		props.setProperty("jitter", "5");
		props.setProperty("multiplier", "2.0");
		props.setProperty("maxDelay", "40");
		props.setProperty("limitedRetries", "1");

		GenericApplicationContext ctx = new GenericApplicationContext();
		ctx.getEnvironment().getPropertySources().addFirst(new PropertiesPropertySource("props", props));
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedClassBeanWithStrings.class));
		ctx.registerBeanDefinition("bpp", new RootBeanDefinition(RetryAnnotationBeanPostProcessor.class));
		ctx.refresh();
		AnnotatedClassBeanWithStrings proxy = ctx.getBean(AnnotatedClassBeanWithStrings.class);
		AnnotatedClassBeanWithStrings target = (AnnotatedClassBeanWithStrings) AopProxyUtils.getSingletonTarget(proxy);

		// 3 = 1 initial invocation + 2 retry attempts
		// Not 3 retry attempts, because RejectMalformedInputException3Predicate rejects
		// a retry if the last exception was a MalformedInputException with message "3".
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessageContaining("3");
		assertThat(target.counter).isEqualTo(3);
		assertThatIOException().isThrownBy(proxy::otherOperation);
		assertThat(target.counter).isEqualTo(4);
		assertThatIOException().isThrownBy(proxy::overrideOperation);
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withPostProcessorForClassWithZeroAttempts() {
		Properties props = new Properties();
		props.setProperty("delay", "10");
		props.setProperty("jitter", "5");
		props.setProperty("multiplier", "2.0");
		props.setProperty("maxDelay", "40");
		props.setProperty("limitedRetries", "0");

		GenericApplicationContext ctx = new GenericApplicationContext();
		ctx.getEnvironment().getPropertySources().addFirst(new PropertiesPropertySource("props", props));
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedClassBeanWithStrings.class));
		ctx.registerBeanDefinition("bpp", new RootBeanDefinition(RetryAnnotationBeanPostProcessor.class));
		ctx.refresh();
		AnnotatedClassBeanWithStrings proxy = ctx.getBean(AnnotatedClassBeanWithStrings.class);
		AnnotatedClassBeanWithStrings target = (AnnotatedClassBeanWithStrings) AopProxyUtils.getSingletonTarget(proxy);

		// 3 = 1 initial invocation + 2 retry attempts
		// Not 3 retry attempts, because RejectMalformedInputException3Predicate rejects
		// a retry if the last exception was a MalformedInputException with message "3".
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessageContaining("3");
		assertThat(target.counter).isEqualTo(3);
		assertThatIOException().isThrownBy(proxy::otherOperation);
		assertThat(target.counter).isEqualTo(4);
		assertThatIOException().isThrownBy(proxy::overrideOperation);
		assertThat(target.counter).isEqualTo(5);
	}

	@Test
	void withEnableAnnotation() throws Exception {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(ConcurrencyLimitAnnotatedBean.class));
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfig.class));
		ctx.refresh();
		ConcurrencyLimitAnnotatedBean proxy = ctx.getBean(ConcurrencyLimitAnnotatedBean.class);
		ConcurrencyLimitAnnotatedBean target = (ConcurrencyLimitAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		Thread thread = new Thread(() -> assertThatIOException().isThrownBy(proxy::retryOperation));
		thread.start();
		assertThatIOException().isThrownBy(proxy::retryOperation);
		thread.join();
		assertThat(target.counter).hasValue(6);
		assertThat(target.threadChange).hasValue(2);
	}

	@Test
	void withEnableAnnotationAndDefaultTargetClass() {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(ctx);
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedMethodBeanWithInterface.class));
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfig.class));
		ctx.refresh();
		AnnotatedInterface proxy = ctx.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withEnableAnnotationAndPreserveTargetClass() {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		RootBeanDefinition bd = new RootBeanDefinition(AnnotatedMethodBeanWithInterface.class);
		bd.setAttribute(AutoProxyUtils.PRESERVE_TARGET_CLASS_ATTRIBUTE, Boolean.TRUE);
		ctx.registerBeanDefinition("bean", bd);
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfig.class));
		ctx.refresh();
		AnnotatedInterface proxy = ctx.getBean(AnnotatedInterface.class);
		AnnotatedMethodBeanWithInterface target = (AnnotatedMethodBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
	}

	@Test
	void withAsyncAnnotation() {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(AsyncAnnotatedBean.class));
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfigWithAsync.class));
		ctx.refresh();
		AsyncAnnotatedBean proxy = ctx.getBean(AsyncAnnotatedBean.class);
		AsyncAnnotatedBean target = (AsyncAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		assertThatExceptionOfType(CompletionException.class).isThrownBy(() -> proxy.retryOperation().join())
				.withCauseInstanceOf(IllegalStateException.class);
		assertThat(target.counter).hasValue(3);
	}

	@Test
	void withPostProcessorForMethodReturningCompletionStage() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(CompletionStageAnnotatedBean.class);
		CompletionStageAnnotatedBean proxy = bf.getBean(CompletionStageAnnotatedBean.class);
		CompletionStageAnnotatedBean target = (CompletionStageAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("3");
		assertThat(target.counter).hasValue(3);
	}

	@Test
	void withPostProcessorForMethodReturningCompletionStageWithInterface() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(CompletionStageBeanWithInterface.class);
		CompletionStageInterface proxy = bf.getBean(CompletionStageInterface.class);
		CompletionStageBeanWithInterface target = (CompletionStageBeanWithInterface) AopProxyUtils.getSingletonTarget(proxy);

		assertThat(AopUtils.isJdkDynamicProxy(proxy)).isTrue();
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("3");
		assertThat(target.counter).hasValue(3);
	}

	@Test
	void withPostProcessorForMethodReturningFailedCompletionStage() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(CompletionStageAnnotatedBean.class);
		CompletionStageAnnotatedBean proxy = bf.getBean(CompletionStageAnnotatedBean.class);
		CompletionStageAnnotatedBean target = (CompletionStageAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		assertThatExceptionOfType(CompletionException.class)
				.isThrownBy(() -> proxy.retryOperationWithFailedStage().toCompletableFuture().join())
				.withCauseExactlyInstanceOf(IOException.class);
		assertThat(target.counter).hasValue(1);
	}

	@Test
	void withPostProcessorForMethodReturningDeferred() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(DeferredAnnotatedBean.class);
		DeferredAnnotatedBean proxy = bf.getBean(DeferredAnnotatedBean.class);
		DeferredAnnotatedBean target = (DeferredAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("3");
		assertThat(target.counter).hasValue(3);
	}

	@Test
	void withPostProcessorForMethodReturningFailedDeferred() {
		DefaultListableBeanFactory bf = createBeanFactoryFor(DeferredAnnotatedBean.class);
		DeferredAnnotatedBean proxy = bf.getBean(DeferredAnnotatedBean.class);
		DeferredAnnotatedBean target = (DeferredAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);

		Deferred<Void> deferred = proxy.retryOperationWithFailedDeferred();
		assertThat(deferred).isSameAs(target.failedDeferred);
		assertThat(deferred.isCancelled()).isTrue();
		assertThat(target.counter).hasValue(1);
	}

	@Test
	void withCacheableAnnotation() {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(CacheableAnnotatedBean.class));
		ctx.registerBeanDefinition("cacheManager", new RootBeanDefinition(ConcurrentMapCacheManager.class));
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfigWithCaching.class));
		ctx.refresh();
		CacheableAnnotatedBean proxy = ctx.getBean(CacheableAnnotatedBean.class);
		CacheableAnnotatedBean target = (CacheableAnnotatedBean) AopProxyUtils.getSingletonTarget(proxy);
		target.cache = ctx.getBean(CacheManager.class).getCache("tests");

		// Simulates the cache being concurrently populated between retry attempts.
		String result = proxy.retryOperation();
		assertThat(result).isEqualTo("concurrently cached value");
		// Only invoked once: the 2nd attempt found the cached value instead of
		// invoking the target again, proving that retry wraps the cache check.
		assertThat(target.counter).hasValue(1);
	}

	@Test
	void withMethodRetryEventListener() throws Exception {
		AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
		ctx.registerBeanDefinition("bean", new RootBeanDefinition(AnnotatedMethodBean.class));
		ctx.registerBeanDefinition("config", new RootBeanDefinition(EnablingConfig.class));
		MethodRetryEventListener listener = new MethodRetryEventListener();
		ctx.addApplicationListener(listener);
		ctx.refresh();
		AnnotatedMethodBean proxy = ctx.getBean(AnnotatedMethodBean.class);
		AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		Method method1 = AnnotatedMethodBean.class.getMethod("retryOperation");
		assertThatIOException().isThrownBy(proxy::retryOperation).withMessage("6");
		assertThat(target.counter).isEqualTo(6);
		assertThat(listener.events).hasSize(7);
		for (int i = 0; i < 6; i++) {
			String msg = Integer.toString(i + 1);
			assertThat(listener.events.get(i))
					.satisfies(event -> assertThat(event.getMethod()).isEqualTo(method1))
					.satisfies(event -> assertThat(event.getFailure()).hasMessage(msg).isInstanceOf(IOException.class))
					.satisfies(event -> assertThat(event.isRetryAborted()).isFalse());
		}
		assertThat(listener.events.get(6))
				.satisfies(event -> assertThat(event.getMethod()).isEqualTo(method1))
				.satisfies(event -> assertThat(event.getFailure()).isInstanceOf(RetryException.class))
				.satisfies(event -> assertThat(event.isRetryAborted()).isTrue());

		listener.events.clear();
		target.counter = 0;
		assertThatNoException().isThrownBy(proxy::retryOperationWithInitialSuccess);
		assertThat(target.counter).isEqualTo(1);
		assertThat(listener.events).isEmpty();

		target.counter = 0;
		Method method2 = AnnotatedMethodBean.class.getMethod("retryOperationWithSuccessAfterInitialFailure");
		assertThatNoException().isThrownBy(proxy::retryOperationWithSuccessAfterInitialFailure);
		assertThat(target.counter).isEqualTo(2);
		assertThat(listener.events).hasSize(1);
		assertThat(listener.events.get(0))
				.satisfies(event -> assertThat(event.getMethod()).isEqualTo(method2))
				.satisfies(event -> assertThat(event.getFailure()).hasMessage("1").isInstanceOf(IOException.class))
				.satisfies(event -> assertThat(event.isRetryAborted()).isFalse());
	}


	@Nested
	class TimeoutTests {

		private final DefaultListableBeanFactory bf = createBeanFactoryFor(AnnotatedMethodBean.class);
		private final AnnotatedMethodBean proxy = bf.getBean(AnnotatedMethodBean.class);
		private final AnnotatedMethodBean target = (AnnotatedMethodBean) AopProxyUtils.getSingletonTarget(proxy);

		@Test
		void timeoutNotExceededAfterInitialSuccess() {
			String result = proxy.retryOperationWithTimeoutNotExceededAfterInitialSuccess();
			assertThat(result).isEqualTo("success");
			// 1 initial attempt + 0 retries
			assertThat(target.counter).isEqualTo(1);
		}

		@Test
		void timeoutNotExceededAndRetriesExhausted() {
			assertThatIOException()
					.isThrownBy(proxy::retryOperationWithTimeoutNotExceededAndRetriesExhausted)
					.withMessage("4");
			// 1 initial attempt + 3 retries
			assertThat(target.counter).isEqualTo(4);
		}

		@Test
		void timeoutExceededAfterInitialFailure() {
			assertThatIOException()
					.isThrownBy(proxy::retryOperationWithTimeoutExceededAfterInitialFailure)
					.withMessage("1");
			// 1 initial attempt + 0 retries
			assertThat(target.counter).isEqualTo(1);
		}

		@Test
		void timeoutExceededAfterFirstDelayButBeforeFirstRetry() {
			assertThatIOException()
					.isThrownBy(proxy::retryOperationWithTimeoutExceededAfterFirstDelayButBeforeFirstRetry)
					.withMessage("1");
			// 1 initial attempt + 0 retries
			assertThat(target.counter).isEqualTo(1);
		}

		@Test
		void timeoutExceededAfterFirstRetry() {
			assertThatIOException()
					.isThrownBy(proxy::retryOperationWithTimeoutExceededAfterFirstRetry)
					.withMessage("2");
			// 1 initial attempt + 1 retry
			assertThat(target.counter).isEqualTo(2);
		}

		@Test
		void timeoutExceededAfterSecondRetry() {
			assertThatIOException()
					.isThrownBy(proxy::retryOperationWithTimeoutExceededAfterSecondRetry)
					.withMessage("3");
			// 1 initial attempt + 2 retries
			assertThat(target.counter).isEqualTo(3);
		}
	}


	private static DefaultListableBeanFactory createBeanFactoryFor(Class<?> beanClass) {
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		bf.registerBeanDefinition("bean", new RootBeanDefinition(beanClass));
		RetryAnnotationBeanPostProcessor bpp = new RetryAnnotationBeanPostProcessor();
		bpp.setBeanFactory(bf);
		bf.addBeanPostProcessor(bpp);
		return bf;
	}


	static class NonAnnotatedBean implements PlainInterface {

		int counter = 0;

		@Override
		public void retryOperation() throws IOException {
			counter++;
			throw new IOException(Integer.toString(counter));
		}
	}


	public interface PlainInterface {

		void retryOperation() throws IOException;
	}


	static class AnnotatedMethodBean {

		int counter = 0;

		@Retryable(maxRetries = 5, delay = 10)
		public void retryOperation() throws IOException {
			counter++;
			throw new IOException(Integer.toString(counter));
		}

		@Retryable(maxRetries = 5, delay = 10)
		public String retryOperationWithInitialSuccess() {
			counter++;
			return "success";
		}

		@Retryable(maxRetries = 5, delay = 10)
		public String retryOperationWithSuccessAfterInitialFailure() throws IOException{
			if (++counter == 1) {
				throw new IOException(Integer.toString(counter));
			}
			return "success";
		}

		@Retryable(timeout = 555, delay = 10)
		public String retryOperationWithTimeoutNotExceededAfterInitialSuccess() {
			counter++;
			return "success";
		}

		@Retryable(timeout = 555, delay = 10)
		public void retryOperationWithTimeoutNotExceededAndRetriesExhausted() throws Exception {
			counter++;
			throw new IOException(Integer.toString(counter));
		}

		@Retryable(timeout = 20, delay = 0)
		public void retryOperationWithTimeoutExceededAfterInitialFailure() throws Exception {
			counter++;
			Thread.sleep(100);
			throw new IOException(Integer.toString(counter));
		}

		@Retryable(timeout = 20, delay = 100) // Delay > Timeout
		public void retryOperationWithTimeoutExceededAfterFirstDelayButBeforeFirstRetry() throws IOException {
			counter++;
			throw new IOException(Integer.toString(counter));
		}

		@Retryable(timeout = 200, delay = 0)
		public void retryOperationWithTimeoutExceededAfterFirstRetry() throws Exception {
			counter++;
			if (counter == 2) {
				Thread.sleep(500);
			}
			throw new IOException(Integer.toString(counter));
		}

		@Retryable(timeout = 200, delay = 0)
		public void retryOperationWithTimeoutExceededAfterSecondRetry() throws Exception {
			counter++;
			if (counter == 3) {
				Thread.sleep(500);
			}
			throw new IOException(Integer.toString(counter));
		}
	}


	static class TimeUnitAnnotatedBean {

		@Retryable(delay = 1, timeUnit = TimeUnit.SECONDS)
		public String secondsOperation() {
			return "seconds";
		}

		@Retryable(delay = 1, timeUnit = TimeUnit.MINUTES)
		public String minutesOperation() {
			return "minutes";
		}

		@Retryable(delay = 1, maxDelay = Long.MAX_VALUE / 2, timeUnit = TimeUnit.SECONDS)
		public String explicitMaxDelayOperation() {
			return "explicit";
		}
	}


	static class AnnotatedMethodBeanWithInterface implements AnnotatedInterface {

		int counter = 0;

		@Override
		public void retryOperation() throws IOException {
			counter++;
			throw new IOException(Integer.toString(counter));
		}
	}


	interface AnnotatedInterface {

		@Retryable(maxRetries = 5, delay = 10)
		void retryOperation() throws IOException;
	}


	static class AnnotatedMethodBeanWithPlainInterface implements PlainInterface {

		int counter = 0;

		@Override
		@Retryable(maxRetries = 5, delay = 10)
		public void retryOperation() throws IOException {
			counter++;
			throw new IOException(Integer.toString(counter));
		}
	}


	@Retryable(delay = 10, jitter = 5, multiplier = 2.0, maxDelay = 40,
			includes = IOException.class, excludes = AccessDeniedException.class,
			predicate = RejectMalformedInputException3Predicate.class)
	static class AnnotatedClassBean {

		int counter = 0;

		public void retryOperation() throws IOException {
			counter++;
			if (counter == 3) {
				throw new MalformedInputException(counter);
			}
			throw new IOException(Integer.toString(counter));
		}

		public void retryOperationWithNestedException() {
			counter++;
			throw new RuntimeException(new IOException(Integer.toString(counter)));
		}

		public void otherOperation() throws IOException {
			counter++;
			throw new AccessDeniedException(Integer.toString(counter));
		}

		@Retryable(value = IOException.class, maxRetries = 1, delay = 10)
		public void overrideOperation() throws IOException {
			counter++;
			throw new AccessDeniedException(Integer.toString(counter));
		}
	}


	@Retryable(delayString = "${delay}", jitterString = "${jitter}",
			multiplierString = "${multiplier}", maxDelayString = "${maxDelay}",
			includes = IOException.class, excludes = AccessDeniedException.class,
			predicate = RejectMalformedInputException3Predicate.class)
	static class AnnotatedClassBeanWithStrings {

		int counter = 0;

		public void retryOperation() throws IOException {
			counter++;
			if (counter == 3) {
				throw new MalformedInputException(counter);
			}
			throw new IOException(Integer.toString(counter));
		}

		public void otherOperation() throws IOException {
			counter++;
			throw new AccessDeniedException(Integer.toString(counter));
		}

		@Retryable(value = IOException.class, maxRetriesString = "${limitedRetries}", delayString = "10ms")
		public void overrideOperation() throws IOException {
			counter++;
			throw new AccessDeniedException(Integer.toString(counter));
		}
	}


	static class ConcurrencyLimitAnnotatedBean {

		AtomicInteger current = new AtomicInteger();

		AtomicInteger counter = new AtomicInteger();

		AtomicInteger threadChange = new AtomicInteger();

		volatile String lastThreadName;

		@ConcurrencyLimit(1)
		@Retryable(maxRetries = 2, delay = 10)
		public void retryOperation() throws IOException, InterruptedException {
			if (current.incrementAndGet() > 1) {
				throw new IllegalStateException();
			}
			Thread.sleep(100);
			current.decrementAndGet();
			if (!Thread.currentThread().getName().equals(lastThreadName)) {
				lastThreadName = Thread.currentThread().getName();
				threadChange.incrementAndGet();
			}
			throw new IOException(Integer.toString(counter.incrementAndGet()));
		}
	}


	static class AsyncAnnotatedBean {

		AtomicInteger counter = new AtomicInteger();

		@Async
		@Retryable(maxRetries = 2, delay = 10)
		public CompletableFuture<Void> retryOperation() {
			throw new IllegalStateException(Integer.toString(counter.incrementAndGet()));
		}
	}


	static class CompletionStageAnnotatedBean {

		AtomicInteger counter = new AtomicInteger();

		@Retryable(maxRetries = 2, delay = 10)
		public CompletionStage<Void> retryOperation() throws IOException {
			throw new IOException(Integer.toString(counter.incrementAndGet()));
		}

		@Retryable(maxRetries = 2, delay = 10)
		public CompletionStage<Void> retryOperationWithFailedStage() {
			return CompletableFuture.failedFuture(new IOException(Integer.toString(counter.incrementAndGet())));
		}
	}


	static class DeferredAnnotatedBean {

		AtomicInteger counter = new AtomicInteger();

		final CompletableDeferred<Void> failedDeferred =
				CompletableDeferredKt.CompletableDeferred((Job) null);

		@Retryable(maxRetries = 2, delay = 10)
		public Deferred<Void> retryOperation() throws IOException {
			throw new IOException(Integer.toString(counter.incrementAndGet()));
		}

		@Retryable(maxRetries = 2, delay = 10)
		public Deferred<Void> retryOperationWithFailedDeferred() {
			this.failedDeferred.completeExceptionally(
					new IOException(Integer.toString(this.counter.incrementAndGet())));
			return this.failedDeferred;
		}
	}


	static class CompletionStageBeanWithInterface implements CompletionStageInterface {

		AtomicInteger counter = new AtomicInteger();

		@Retryable(maxRetries = 2, delay = 10)
		@Override
		// Covariant return type: the interface method declares CompletionStage.
		public CompletableFuture<Void> retryOperation() throws IOException {
			throw new IOException(Integer.toString(counter.incrementAndGet()));
		}
	}


	interface CompletionStageInterface {

		CompletionStage<Void> retryOperation() throws IOException;
	}


	static class CacheableAnnotatedBean {

		AtomicInteger counter = new AtomicInteger();

		@Nullable Cache cache;

		@Cacheable("tests")
		@Retryable(maxRetries = 2, delay = 10)
		public String retryOperation() {
			if (counter.incrementAndGet() == 1) {
				this.cache.put(SimpleKey.EMPTY, "concurrently cached value");
				throw new IllegalStateException();
			}
			return "result";
		}
	}


	@EnableResilientMethods
	static class EnablingConfig {
	}


	@EnableAsync
	@EnableResilientMethods
	static class EnablingConfigWithAsync {
	}


	@EnableCaching
	@EnableResilientMethods
	static class EnablingConfigWithCaching {
	}

}
