/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.context.annotation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.junit.jupiter.api.Test;

import org.springframework.aot.test.generate.TestGenerationContext;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.DestructionAwareBeanPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.MergedBeanDefinitionPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.annotation.lifecyclemethods.InitDestroyBean;
import org.springframework.context.annotation.lifecyclemethods.PackagePrivateInitDestroyBean;
import org.springframework.context.aot.ApplicationContextAotGenerator;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.test.tools.CompileWithForkedClassLoader;
import org.springframework.core.test.tools.Compiled;
import org.springframework.core.test.tools.TestCompiler;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests which verify expected <em>init</em> and <em>destroy</em> bean lifecycle
 * behavior as requested in
 * <a href="https://github.com/spring-projects/spring-framework/issues/8455" target="_blank">SPR-3775</a>.
 *
 * <p>Specifically, combinations of the following are tested:
 * <ul>
 * <li>{@link InitializingBean} &amp; {@link DisposableBean} interfaces</li>
 * <li>Custom {@link RootBeanDefinition#getInitMethodName() init} &amp;
 * {@link RootBeanDefinition#getDestroyMethodName() destroy} methods</li>
 * <li>JSR 250's {@link jakarta.annotation.PostConstruct @PostConstruct} &amp;
 * {@link jakarta.annotation.PreDestroy @PreDestroy} annotations</li>
 * </ul>
 *
 * @author Sam Brannen
 * @since 2.5
 */
class InitDestroyMethodLifecycleTests {

	@Test
	void initDestroyMethods() {
		Class<?> beanClass = InitDestroyBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "initMethod", "destroyMethod");
		InitDestroyBean bean = beanFactory.getBean(InitDestroyBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("initMethod");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("destroyMethod");
	}

	@Test
	void initializingDisposableInterfaces() {
		Class<?> beanClass = CustomInitializingDisposableBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "customInit", "customDestroy");
		CustomInitializingDisposableBean bean = beanFactory.getBean(CustomInitializingDisposableBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("afterPropertiesSet", "customInit");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("destroy", "customDestroy");
	}

	@Test
	void initializingDisposableInterfacesWithShadowedMethods() {
		Class<?> beanClass = InitializingDisposableWithShadowedMethodsBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "afterPropertiesSet", "destroy");
		InitializingDisposableWithShadowedMethodsBean bean = beanFactory.getBean(InitializingDisposableWithShadowedMethodsBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("InitializingBean.afterPropertiesSet");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("DisposableBean.destroy");
	}

	@Test
	void jakartaAnnotations() {
		Class<?> beanClass = CustomAnnotatedInitDestroyBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "customInit", "customDestroy");
		CustomAnnotatedInitDestroyBean bean = beanFactory.getBean(CustomAnnotatedInitDestroyBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("postConstruct", "afterPropertiesSet", "customInit");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("preDestroy", "destroy", "customDestroy");
	}

	@Test
	void jakartaAnnotationsWithShadowedMethods() {
		Class<?> beanClass = CustomAnnotatedInitDestroyWithShadowedMethodsBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "customInit", "customDestroy");
		CustomAnnotatedInitDestroyWithShadowedMethodsBean bean = beanFactory.getBean(CustomAnnotatedInitDestroyWithShadowedMethodsBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("@PostConstruct.afterPropertiesSet", "customInit");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("@PreDestroy.destroy", "customDestroy");
	}

	@Test
	void jakartaAnnotationsWithCustomPrivateInitDestroyMethods() {
		Class<?> beanClass = CustomAnnotatedPrivateInitDestroyBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "customInit1", "customDestroy1");
		CustomAnnotatedPrivateInitDestroyBean bean = beanFactory.getBean(CustomAnnotatedPrivateInitDestroyBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("@PostConstruct.privateCustomInit1", "afterPropertiesSet");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("@PreDestroy.privateCustomDestroy1", "destroy");
	}

	@Test
	void jakartaAnnotationsCustomPrivateInitDestroyMethodsWithTheSameMethodNames() {
		Class<?> beanClass = CustomAnnotatedPrivateSameNameInitDestroyBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "customInit", "customDestroy");
		CustomAnnotatedPrivateSameNameInitDestroyBean bean = beanFactory.getBean(CustomAnnotatedPrivateSameNameInitDestroyBean.class);

		assertThat(bean.initMethods).as("init-methods").containsExactly(
				"@PostConstruct.privateCustomInit1",
				"@PostConstruct.sameNameCustomInit1",
				"afterPropertiesSet",
				"customInit"
			);

		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly(
				"@PreDestroy.sameNameCustomDestroy1",
				"@PreDestroy.privateCustomDestroy1",
				"destroy",
				"customDestroy"
			);
	}

	@Test
	void jakartaAnnotationsCustomPackagePrivateInitDestroyMethodsWithTheSameMethodNames() {
		Class<?> beanClass = SubPackagePrivateInitDestroyBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "initMethod", "destroyMethod");
		SubPackagePrivateInitDestroyBean bean = beanFactory.getBean(SubPackagePrivateInitDestroyBean.class);

		assertThat(bean.initMethods).as("init-methods").containsExactly(
				"PackagePrivateInitDestroyBean.postConstruct",
				"SubPackagePrivateInitDestroyBean.postConstruct",
				"InitializingBean.afterPropertiesSet",
				"initMethod"
			);

		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly(
				"SubPackagePrivateInitDestroyBean.preDestroy",
				"PackagePrivateInitDestroyBean.preDestroy",
				"DisposableBean.destroy",
				"destroyMethod"
			);
	}

	/**
	 * @see org.springframework.context.aot.ApplicationContextAotGeneratorTests#processAheadOfTimeWhenHasMultipleInitDestroyMethods
	 */
	@Test
	@CompileWithForkedClassLoader
	void jakartaAnnotationsWithCustomSameMethodNamesWithAotProcessingAndAotRuntime() {
		Class<CustomAnnotatedPrivateSameNameInitDestroyBean> beanClass = CustomAnnotatedPrivateSameNameInitDestroyBean.class;
		GenericApplicationContext applicationContext = new GenericApplicationContext();

		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);

		RootBeanDefinition beanDefinition = new RootBeanDefinition(beanClass);
		beanDefinition.setInitMethodName("customInit");
		beanDefinition.setDestroyMethodName("customDestroy");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			GenericApplicationContext aotApplicationContext = createApplicationContext(initializer);
			CustomAnnotatedPrivateSameNameInitDestroyBean bean = aotApplicationContext.getBean("lifecycleTestBean", beanClass);

			assertThat(bean.initMethods).as("init-methods").containsExactly(
					"@PostConstruct.privateCustomInit1",
					"@PostConstruct.sameNameCustomInit1",
					"afterPropertiesSet",
					"customInit"
				);

			aotApplicationContext.close();
			assertThat(bean.destroyMethods).as("destroy-methods").containsExactly(
					"@PreDestroy.sameNameCustomDestroy1",
					"@PreDestroy.privateCustomDestroy1",
					"destroy",
					"customDestroy"
				);
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void jakartaAnnotationsWithPackagePrivateInitDestroyMethodsWithAotProcessingAndAotRuntime() {
		Class<SubPackagePrivateInitDestroyBean> beanClass = SubPackagePrivateInitDestroyBean.class;
		GenericApplicationContext applicationContext = new GenericApplicationContext();

		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);

		RootBeanDefinition beanDefinition = new RootBeanDefinition(beanClass);
		beanDefinition.setInitMethodName("initMethod");
		beanDefinition.setDestroyMethodName("destroyMethod");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			GenericApplicationContext aotApplicationContext = createApplicationContext(initializer);
			SubPackagePrivateInitDestroyBean bean = aotApplicationContext.getBean("lifecycleTestBean", beanClass);

			assertThat(bean.initMethods).as("init-methods").containsExactly(
					"PackagePrivateInitDestroyBean.postConstruct",
					"SubPackagePrivateInitDestroyBean.postConstruct",
					"InitializingBean.afterPropertiesSet",
					"initMethod"
				);

			aotApplicationContext.close();
			assertThat(bean.destroyMethods).as("destroy-methods").containsExactly(
					"SubPackagePrivateInitDestroyBean.preDestroy",
					"PackagePrivateInitDestroyBean.preDestroy",
					"DisposableBean.destroy",
					"destroyMethod"
				);
		});
	}

	@Test
	void allLifecycleMechanismsAtOnce() {
		Class<?> beanClass = AllInOneBean.class;
		DefaultListableBeanFactory beanFactory = createBeanFactoryAndRegisterBean(beanClass, "afterPropertiesSet", "destroy");
		AllInOneBean bean = beanFactory.getBean(AllInOneBean.class);
		assertThat(bean.initMethods).as("init-methods").containsExactly("afterPropertiesSet");
		beanFactory.destroySingletons();
		assertThat(bean.destroyMethods).as("destroy-methods").containsExactly("destroy");
	}

	@Test
	@CompileWithForkedClassLoader
	void annotatedInterfaceCallbacksAreInvokedOnceDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);
		RootBeanDefinition beanDefinition = new RootBeanDefinition(CustomAnnotatedInitDestroyWithShadowedMethodsBean.class);
		beanDefinition.setInitMethodNames("afterPropertiesSet", "customInit");
		beanDefinition.setDestroyMethodNames("destroy", "customDestroy");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			CustomAnnotatedInitDestroyWithShadowedMethodsBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(CustomAnnotatedInitDestroyWithShadowedMethodsBean.class);
				assertThat(bean.initMethods).containsExactly("@PostConstruct.afterPropertiesSet", "customInit");
			}
			assertThat(bean.destroyMethods).containsExactly("@PreDestroy.destroy");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void inheritedPreDestroyCallbacksRunOnceInAnnotationOrderDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(applicationContext.getDefaultListableBeanFactory());
		applicationContext.registerBean(AnnotatedDestroyFirstBean.class);
		applicationContext.registerBean(AnnotatedDestroyLastBean.class);
		applicationContext.registerBean(AnnotatedCloseBeforeDestroyBean.class);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			AnnotatedDestroyFirstBean first;
			AnnotatedDestroyLastBean last;
			AnnotatedCloseBeforeDestroyBean closeBeforeDestroy;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				first = aotContext.getBean(AnnotatedDestroyFirstBean.class);
				last = aotContext.getBean(AnnotatedDestroyLastBean.class);
				closeBeforeDestroy = aotContext.getBean(AnnotatedCloseBeforeDestroyBean.class);
			}
			assertThat(first.calls).containsExactly("destroy", "preDestroy");
			assertThat(last.calls).containsExactly("preDestroy", "destroy");
			assertThat(closeBeforeDestroy.calls).containsExactly("close", "destroy");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void annotatedCloseFailureSkipsRemainingAnnotationsDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);
		RootBeanDefinition beanDefinition = new RootBeanDefinition(FailingAnnotatedCloseBean.class);
		beanDefinition.setDestroyMethodName("finish");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			FailingAnnotatedCloseBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(FailingAnnotatedCloseBean.class);
			}
			assertThat(bean.calls).containsExactly("beforeClose", "close", "destroy", "finish");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void runtimePostProcessorDoesNotDuplicateGeneratedDestroyCallback() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(applicationContext.getDefaultListableBeanFactory());
		applicationContext.registerBean(PreDestroyBase.class);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			PreDestroyBase bean;
			try (GenericApplicationContext aotContext = new GenericApplicationContext()) {
				initializer.initialize(aotContext);
				aotContext.getBeanFactory().addBeanPostProcessor(new RuntimeDestroyPostProcessor());
				aotContext.refresh();
				bean = aotContext.getBean(PreDestroyBase.class);
			}
			assertThat(bean.calls).containsExactly("preDestroy");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void annotatedCloseIsInvokedBeforeDestroyAndSuppressesRemainingConfiguredMethods() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);
		RootBeanDefinition beanDefinition = new RootBeanDefinition(AnnotatedCloseWithDestroyBean.class);
		beanDefinition.setDestroyMethodNames("close", "customDestroy");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			AnnotatedCloseWithDestroyBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(AnnotatedCloseWithDestroyBean.class);
			}
			assertThat(bean.destroyMethods).containsExactly("close", "destroy");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void privateAnnotatedMethodsRemainDistinctFromSameNamedCallbacksDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);
		RootBeanDefinition beanDefinition = new RootBeanDefinition(SameNamedCallbacksBean.class);
		beanDefinition.setDestroyMethodName("customDestroy");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			SameNamedCallbacksBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(SameNamedCallbacksBean.class);
				assertThat(bean.initMethods).containsExactly("annotated afterPropertiesSet", "afterPropertiesSet");
			}
			assertThat(bean.destroyMethods).containsExactly("annotated customDestroy", "customDestroy");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void interfaceCallbacksOnFactoryMethodResultRetainTheirOrderDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(applicationContext.getDefaultListableBeanFactory());
		applicationContext.registerBean(FactoryLifecycleConfiguration.class);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			PackagePrivateInitDestroyBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(PackagePrivateInitDestroyBean.class);
				assertThat(bean.initMethods).containsExactly(
						"PackagePrivateInitDestroyBean.postConstruct", "afterPropertiesSet", "initMethod");
			}
			assertThat(bean.destroyMethods).containsExactly(
					"PackagePrivateInitDestroyBean.preDestroy", "destroy", "destroyMethod");
		});
	}

	@Test
	@CompileWithForkedClassLoader
	void annotatedDestroyMethodRespectsDisabledInferenceDuringAotRuntime() {
		GenericApplicationContext applicationContext = new GenericApplicationContext();
		DefaultListableBeanFactory beanFactory = applicationContext.getDefaultListableBeanFactory();
		AnnotationConfigUtils.registerAnnotationConfigProcessors(beanFactory);
		RootBeanDefinition beanDefinition = new RootBeanDefinition(AnnotatedCloseableBean.class);
		beanDefinition.setDestroyMethodName("");
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		testCompiledResult(applicationContext, (initializer, compiled) -> {
			AnnotatedCloseableBean bean;
			try (GenericApplicationContext aotContext = createApplicationContext(initializer)) {
				bean = aotContext.getBean(AnnotatedCloseableBean.class);
			}
			assertThat(bean.destroyMethods).containsExactly("preDestroy");
		});
	}


	private static DefaultListableBeanFactory createBeanFactoryAndRegisterBean(Class<?> beanClass,
			String initMethodName, String destroyMethodName) {

		DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
		beanFactory.addBeanPostProcessor(new CommonAnnotationBeanPostProcessor());

		RootBeanDefinition beanDefinition = new RootBeanDefinition(beanClass);
		beanDefinition.setInitMethodName(initMethodName);
		beanDefinition.setDestroyMethodName(destroyMethodName);
		beanFactory.registerBeanDefinition("lifecycleTestBean", beanDefinition);

		return beanFactory;
	}

	private static GenericApplicationContext createApplicationContext(
			ApplicationContextInitializer<GenericApplicationContext> initializer) {

		GenericApplicationContext context = new GenericApplicationContext();
		initializer.initialize(context);
		context.refresh();

		return context;
	}

	@SuppressWarnings("unchecked")
	private static void testCompiledResult(GenericApplicationContext applicationContext,
			BiConsumer<ApplicationContextInitializer<GenericApplicationContext>, Compiled> result) {

		TestCompiler.forSystem().with(processAheadOfTime(applicationContext)).compile(compiled ->
				result.accept(compiled.getInstance(ApplicationContextInitializer.class), compiled));
	}

	private static TestGenerationContext processAheadOfTime(GenericApplicationContext applicationContext) {
		ApplicationContextAotGenerator generator = new ApplicationContextAotGenerator();
		TestGenerationContext generationContext = new TestGenerationContext();
		generator.processAheadOfTime(applicationContext, generationContext);
		generationContext.writeGeneratedContent();
		return generationContext;
	}


	static class InitializingDisposableWithShadowedMethodsBean extends InitDestroyBean implements
			InitializingBean, DisposableBean {

		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("InitializingBean.afterPropertiesSet");
		}

		@Override
		public void destroy() {
			this.destroyMethods.add("DisposableBean.destroy");
		}
	}


	static class CustomInitDestroyBean {

		final List<String> initMethods = new ArrayList<>();
		final List<String> destroyMethods = new ArrayList<>();

		public void customInit() {
			this.initMethods.add("customInit");
		}

		public void customDestroy() {
			this.destroyMethods.add("customDestroy");
		}
	}


	static class CustomAnnotatedPrivateInitDestroyBean extends CustomInitializingDisposableBean {

		@PostConstruct
		private void customInit1() {
			this.initMethods.add("@PostConstruct.privateCustomInit1");
		}

		@PreDestroy
		private void customDestroy1() {
			this.destroyMethods.add("@PreDestroy.privateCustomDestroy1");
		}
	}


	static class CustomAnnotatedPrivateSameNameInitDestroyBean extends CustomAnnotatedPrivateInitDestroyBean {

		@PostConstruct
		@SuppressWarnings("unused")
		private void customInit1() {
			this.initMethods.add("@PostConstruct.sameNameCustomInit1");
		}

		@PreDestroy
		@SuppressWarnings("unused")
		private void customDestroy1() {
			this.destroyMethods.add("@PreDestroy.sameNameCustomDestroy1");
		}
	}


	static class CustomInitializingDisposableBean extends CustomInitDestroyBean
			implements InitializingBean, DisposableBean {

		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("afterPropertiesSet");
		}

		@Override
		public void destroy() {
			this.destroyMethods.add("destroy");
		}
	}


	static class CustomAnnotatedInitDestroyBean extends CustomInitializingDisposableBean {

		@PostConstruct
		public void postConstruct() {
			this.initMethods.add("postConstruct");
		}

		@PreDestroy
		public void preDestroy() {
			this.destroyMethods.add("preDestroy");
		}
	}


	static class CustomAnnotatedInitDestroyWithShadowedMethodsBean extends CustomInitializingDisposableBean {

		@PostConstruct
		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("@PostConstruct.afterPropertiesSet");
		}

		@PreDestroy
		@Override
		public void destroy() {
			this.destroyMethods.add("@PreDestroy.destroy");
		}
	}


	static class AllInOneBean implements InitializingBean, DisposableBean {

		final List<String> initMethods = new ArrayList<>();
		final List<String> destroyMethods = new ArrayList<>();

		@PostConstruct
		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("afterPropertiesSet");
		}

		@PreDestroy
		@Override
		public void destroy() {
			this.destroyMethods.add("destroy");
		}
	}


	static class SubPackagePrivateInitDestroyBean extends PackagePrivateInitDestroyBean
			implements InitializingBean, DisposableBean {

		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("InitializingBean.afterPropertiesSet");
		}

		@Override
		public void destroy() {
			this.destroyMethods.add("DisposableBean.destroy");
		}

		@PostConstruct
		void postConstruct() {
			this.initMethods.add("SubPackagePrivateInitDestroyBean.postConstruct");
		}

		@PreDestroy
		void preDestroy() {
			this.destroyMethods.add("SubPackagePrivateInitDestroyBean.preDestroy");
		}
	}


	@Configuration(proxyBeanMethods = false)
	static class FactoryLifecycleConfiguration {

		@Bean(initMethod = "initMethod", destroyMethod = "destroyMethod")
		PackagePrivateInitDestroyBean lifecycleTestBean() {
			return new FactoryLifecycleBean();
		}
	}


	static class FactoryLifecycleBean extends PackagePrivateInitDestroyBean implements InitializingBean, DisposableBean {

		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("afterPropertiesSet");
		}

		@Override
		public void destroy() {
			this.destroyMethods.add("destroy");
		}
	}


	static class PreDestroyBase {

		final List<String> calls = new ArrayList<>();

		@PreDestroy
		void preDestroy() {
			this.calls.add("preDestroy");
		}
	}


	static class RuntimeDestroyPostProcessor
			implements MergedBeanDefinitionPostProcessor, DestructionAwareBeanPostProcessor {

		@Override
		public void postProcessMergedBeanDefinition(RootBeanDefinition definition, Class<?> type, String name) {
			if (PreDestroyBase.class.isAssignableFrom(type)) {
				definition.registerExternallyManagedDestroyMethod("preDestroy");
			}
		}

		@Override
		public boolean requiresDestruction(Object bean) {
			return bean instanceof PreDestroyBase;
		}

		@Override
		public void postProcessBeforeDestruction(Object bean, String name) {
			((PreDestroyBase) bean).preDestroy();
		}
	}



	static class AnnotatedDestroyFirstBean extends PreDestroyBase implements DisposableBean {

		@Override
		@PreDestroy
		public void destroy() {
			this.calls.add("destroy");
		}
	}


	static class DestroyBase implements DisposableBean {

		final List<String> calls = new ArrayList<>();

		@Override
		@PreDestroy
		public void destroy() {
			this.calls.add("destroy");
		}
	}


	static class AnnotatedDestroyLastBean extends DestroyBase {

		@PreDestroy
		void preDestroy() {
			this.calls.add("preDestroy");
		}
	}



	static class AnnotatedCloseBeforeDestroyBean extends DestroyBase implements AutoCloseable {

		@Override
		@PreDestroy
		public void close() {
			this.calls.add("close");
		}
	}


	static class FailingAnnotatedCloseBase extends PreDestroyBase implements AutoCloseable {

		@Override
		@PreDestroy
		public void close() {
			this.calls.add("close");
			throw new IllegalStateException("Close failed");
		}
	}


	static class FailingAnnotatedCloseBean extends FailingAnnotatedCloseBase implements DisposableBean {

		@PreDestroy
		void beforeClose() {
			this.calls.add("beforeClose");
		}

		@Override
		public void destroy() {
			this.calls.add("destroy");
		}

		void finish() {
			this.calls.add("finish");
		}
	}



	static class AnnotatedCloseableBean implements AutoCloseable {

		final List<String> destroyMethods = new ArrayList<>();

		@PreDestroy
		void preDestroy() {
			this.destroyMethods.add("preDestroy");
		}

		@Override
		public void close() {
			this.destroyMethods.add("close");
		}
	}


	static class AnnotatedCloseWithDestroyBean extends CustomInitDestroyBean implements AutoCloseable, DisposableBean {

		@PreDestroy
		@Override
		public void close() {
			this.destroyMethods.add("close");
		}

		@Override
		public void destroy() {
			this.destroyMethods.add("destroy");
		}
	}


	static class PrivateAnnotatedCallbacksBean {

		final List<String> initMethods = new ArrayList<>();

		final List<String> destroyMethods = new ArrayList<>();

		@PostConstruct
		private void afterPropertiesSet() {
			this.initMethods.add("annotated afterPropertiesSet");
		}

		@PreDestroy
		private void customDestroy() {
			this.destroyMethods.add("annotated customDestroy");
		}
	}


	static class SameNamedCallbacksBean extends PrivateAnnotatedCallbacksBean implements InitializingBean {

		@Override
		public void afterPropertiesSet() {
			this.initMethods.add("afterPropertiesSet");
		}

		public void customDestroy() {
			this.destroyMethods.add("customDestroy");
		}
	}

}
