/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans.factory.support;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.config.SmartInstantiationAwareBeanPostProcessor;
import org.springframework.core.ResolvableType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A by-type lookup that overlaps the publication of a matching singleton must not
 * leave a stale result in the by-type cache. Here the bean's factory method declares
 * {@link Iface}, so only its instance matches the looked-up type.
 */
class BeanNamesByTypeCacheRaceTests {

	private static final ResolvableType HOLDER_OF_STRING = ResolvableType.forClassWithGenerics(Holder.class, String.class);


	@Test
	void classLookupOverlappingPublication() throws Exception {
		assertLookupOverlappingPublication(bf -> bf.getBeanNamesForType(Impl.class));
	}

	@Test
	void singletonClassLookupOverlappingPublication() throws Exception {
		assertLookupOverlappingPublication(bf -> bf.getBeanNamesForType(Impl.class, false, true));
	}

	@Test
	void genericLookupOverlappingPublication() throws Exception {
		assertLookupOverlappingPublication(bf -> bf.getBeanNamesForType(HOLDER_OF_STRING));
	}

	@Test
	void singletonGenericLookupOverlappingPublication() throws Exception {
		assertLookupOverlappingPublication(bf -> bf.getBeanNamesForType(HOLDER_OF_STRING, false, true));
	}

	@Test
	void lookupOverlappingRegisterSingleton() {
		AtomicReference<String @Nullable []> overlapping = new AtomicReference<>();
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory() {
			@Override
			protected void addSingleton(String beanName, Object singletonObject) {
				super.addSingleton(beanName, singletonObject);
				// Published, but not registered as a manual singleton yet
				overlapping.set(getBeanNamesForType(Impl.class));
			}
		};
		bf.freezeConfiguration();

		bf.registerSingleton("impl", new Impl());

		assertThat(overlapping.get()).isEmpty();
		assertThat(bf.getBeanNamesForType(Impl.class)).containsExactly("impl");
	}

	/**
	 * Pause the lookup after it has checked bean "impl", publish "impl" from the
	 * test thread, then let the lookup complete (and cache) its result.
	 */
	private void assertLookupOverlappingPublication(Function<DefaultListableBeanFactory, String[]> lookup)
			throws Exception {

		CountDownLatch lookupPaused = new CountDownLatch(1);
		CountDownLatch published = new CountDownLatch(1);
		CompletableFuture<String[]> result = new CompletableFuture<>();
		DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
		Thread lookupThread = new Thread(() -> {
			try {
				result.complete(lookup.apply(bf));
			}
			catch (Throwable ex) {
				result.completeExceptionally(ex);
			}
		}, "lookup");

		RootBeanDefinition impl = new RootBeanDefinition(BeanNamesByTypeCacheRaceTests.class);
		impl.setFactoryMethodName("createImpl");
		bf.registerBeanDefinition("impl", impl);
		// Checked after "impl" in registration order: the lookup pauses here.
		bf.registerBeanDefinition("later", new RootBeanDefinition(Object.class));
		bf.addBeanPostProcessor(new SmartInstantiationAwareBeanPostProcessor() {
			@Override
			public @Nullable Class<?> predictBeanType(Class<?> beanClass, String beanName) {
				if (beanName.equals("later") && Thread.currentThread() == lookupThread &&
						lookupPaused.getCount() > 0) {
					lookupPaused.countDown();
					try {
						published.await(10, TimeUnit.SECONDS);
					}
					catch (InterruptedException ex) {
						Thread.currentThread().interrupt();
					}
				}
				return null;
			}
		});
		bf.freezeConfiguration();

		lookupThread.start();
		try {
			assertThat(lookupPaused.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(bf.getBean("impl")).isInstanceOf(Impl.class);
		}
		finally {
			published.countDown();
		}
		// The overlapping lookup itself ran before "impl" was published...
		assertThat(result.get(10, TimeUnit.SECONDS)).isEmpty();
		lookupThread.join(10_000);

		// ...but its result must not stay cached.
		assertThat(lookup.apply(bf)).containsExactly("impl");
	}

	public static Iface createImpl() {
		return new Impl();
	}


	interface Iface {
	}

	interface Holder<T> {
	}

	static class Impl implements Iface, Holder<String> {
	}

}
