/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans.factory;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.config.RuntimeBeanReference;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.beans.testfixture.beans.LifecycleBean;
import org.springframework.beans.testfixture.beans.TestBean;

/**
 * Benchmark for retrieving various bean types from the {@link DefaultListableBeanFactory}.
 *
 * @author Brian Clozel
 */
@BenchmarkMode(Mode.Throughput)
public class DefaultListableBeanFactoryBenchmark {

	public static class Shared {
		public DefaultListableBeanFactory beanFactory;
	}

	@State(Scope.Benchmark)
	public static class PrototypeCreationState extends Shared {

		@Param({"simple", "dependencyCheck", "constructor", "constructorArgument", "properties", "resolvedProperties"})
		public String mode;

		@Setup
		public void setup() {
			this.beanFactory = new DefaultListableBeanFactory();
			RootBeanDefinition rbd = new RootBeanDefinition(TestBean.class);

			switch (this.mode) {
				case "simple" -> {
				}
				case "dependencyCheck" -> {
					rbd = new RootBeanDefinition(LifecycleBean.class);
					rbd.setDependencyCheck(RootBeanDefinition.DEPENDENCY_CHECK_OBJECTS);
					this.beanFactory.addBeanPostProcessor(new LifecycleBean.PostProcessor());
				}
				case "constructor" -> {
					rbd.getConstructorArgumentValues().addGenericArgumentValue("juergen");
					rbd.getConstructorArgumentValues().addGenericArgumentValue("99");
				}
				case "constructorArgument" -> {
					rbd.getConstructorArgumentValues().addGenericArgumentValue(new RuntimeBeanReference("spouse"));
					this.beanFactory.registerBeanDefinition("test", rbd);
					this.beanFactory.registerBeanDefinition("spouse", new RootBeanDefinition(TestBean.class));
				}
				case "properties" -> {
					rbd.getPropertyValues().add("name", "juergen");
					rbd.getPropertyValues().add("age", "99");
				}
				case "resolvedProperties" -> {
					rbd.getPropertyValues().add("spouse", new RuntimeBeanReference("spouse"));
					this.beanFactory.registerBeanDefinition("spouse", new RootBeanDefinition(TestBean.class));
				}
			}
			rbd.setScope(BeanDefinition.SCOPE_PROTOTYPE);
			this.beanFactory.registerBeanDefinition("test", rbd);
			this.beanFactory.freezeConfiguration();
		}

	}

	@Benchmark
	public Object prototypeCreation(PrototypeCreationState state) {
		return state.beanFactory.getBean("test");
	}

	@State(Scope.Benchmark)
	public static class SingletonLookupState extends Shared {

		@Setup
		public void setup() {
			this.beanFactory = new DefaultListableBeanFactory();
			this.beanFactory.registerBeanDefinition("test", new RootBeanDefinition(TestBean.class));
			this.beanFactory.freezeConfiguration();
		}
	}

	@Benchmark
	public Object singletLookup(SingletonLookupState state) {
		return state.beanFactory.getBean("test");
	}

	@Benchmark
	public Object singletLookupByType(SingletonLookupState state) {
		return state.beanFactory.getBean(TestBean.class);
	}

	@State(Scope.Benchmark)
	public static class SingletonLookupManyBeansState extends Shared {

		@Setup
		public void setup() {
			this.beanFactory = new DefaultListableBeanFactory();
			this.beanFactory.registerBeanDefinition("test", new RootBeanDefinition(TestBean.class));
			for (int i = 0; i < 1000; i++) {
				this.beanFactory.registerBeanDefinition("a" + i, new RootBeanDefinition(A.class));
			}
			this.beanFactory.freezeConfiguration();
		}
	}

	// See SPR-6870
	@Benchmark
	public Object singletLookupByTypeManyBeans(SingletonLookupState state) {
		return state.beanFactory.getBean(B.class);
	}

	@State(Scope.Benchmark)
	public static class PrimaryConflictState extends Shared {

		@Param({"10", "1000"})
		public int primaryBeans;

		public DependencyDescriptor descriptor;

		@Setup
		public void setup() throws NoSuchFieldException {
			this.beanFactory = new DefaultListableBeanFactory();
			this.beanFactory.registerBeanDefinition("spouse", new RootBeanDefinition(TestBean.class));
			// Primary singletons of an unrelated type, not instantiated yet
			for (int i = 0; i < this.primaryBeans; i++) {
				RootBeanDefinition rbd = new RootBeanDefinition(A.class);
				rbd.setPrimary(true);
				this.beanFactory.registerBeanDefinition("primary" + i, rbd);
			}
			this.beanFactory.freezeConfiguration();
			this.descriptor = new DependencyDescriptor(TestBean.class.getDeclaredField("spouse"), true);
		}
	}

	// Resolution by dependency name checks each primary bean for a conflict
	@Benchmark
	public Object resolveByNameWithPrimaryBeans(PrimaryConflictState state) {
		return state.beanFactory.resolveDependency(state.descriptor, null);
	}

	static class A {
	}

	static class B {
	}

}
