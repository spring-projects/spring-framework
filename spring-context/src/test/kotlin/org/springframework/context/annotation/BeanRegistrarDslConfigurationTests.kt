/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.context.annotation

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.BeanRegistrarDsl
import org.springframework.beans.factory.InitializingBean
import org.springframework.beans.factory.NoSuchBeanDefinitionException
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.beans.factory.getBean
import org.springframework.beans.factory.getBeanProvider
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.mock.env.MockEnvironment
import java.util.function.Supplier

/**
 * Kotlin tests leveraging [BeanRegistrarDsl].
 *
 * @author Sebastien Deleuze
 */
class BeanRegistrarDslConfigurationTests {

	@Test
	fun beanRegistrar() {
		val context = AnnotationConfigApplicationContext()
		context.register(BeanRegistrarKotlinConfiguration::class.java)
		context.environment = MockEnvironment().withProperty("hello.world", "Hello World!")
		context.refresh()
		assertThat(context.getBean<Bar>().foo).isEqualTo(context.getBean<Foo>())
		assertThat(context.getBean<Foo>("foo")).isEqualTo(context.getBean<Foo>("fooAlias"))
		assertThatThrownBy { context.getBean<Baz>() }.isInstanceOf(NoSuchBeanDefinitionException::class.java)
		assertThat(context.getBean<Init>().initialized).isTrue()
		val beanDefinition = context.getBeanDefinition("bar")
		assertThat(beanDefinition.scope).isEqualTo(BeanDefinition.SCOPE_PROTOTYPE)
		assertThat(beanDefinition.isLazyInit).isTrue()
		assertThat(beanDefinition.description).isEqualTo("Custom description")
	}

	@Test
	fun beanRegistrarWithProfile() {
		val context = AnnotationConfigApplicationContext()
		context.register(BeanRegistrarKotlinConfiguration::class.java)
		context.environment = MockEnvironment().withProperty("hello.world", "Hello World!")
		context.environment.addActiveProfile("baz")
		context.refresh()
		assertThat(context.getBean<Bar>().foo).isEqualTo(context.getBean<Foo>())
		assertThat(context.getBean<Baz>().message).isEqualTo("Hello World!")
		assertThat(context.getBean<Init>().initialized).isTrue()
	}

	@Test
	fun genericBeanRegistrar() {
		val context = AnnotationConfigApplicationContext(GenericBeanRegistrarKotlinConfiguration::class.java)
		val beanDefinition = context.getBeanDefinition("fooSupplier") as RootBeanDefinition
		assertThat(beanDefinition.resolvableType.resolveGeneric(0)).isEqualTo(Foo::class.java)
	}

	@Test
	fun chainedBeanRegistrar() {
		val context = AnnotationConfigApplicationContext(ChainedBeanRegistrarKotlinConfiguration::class.java)
		assertThat(context.getBean<Bar>().foo).isEqualTo(context.getBean<Foo>())
	}

	@Test
	fun multipleBeanRegistrars() {
		val context = AnnotationConfigApplicationContext(MultipleBeanRegistrarsKotlinConfiguration::class.java)
		assertThat(context.getBeanProvider<Foo>().singleOrNull()).isNotNull
		assertThat(context.getBeanProvider<Bar>().singleOrNull()).isNotNull
	}

	@Test
	fun scopedBeanRegistrar() {
		val context = AnnotationConfigApplicationContext(ScopedBeanRegistrarKotlinConfiguration::class.java)
		assertThat(context.getBeanDefinition("foo").scope).isEqualTo("custom")
		assertThat(context.getBeanDefinition("bar").scope).isEqualTo("custom")
		val initName = context.getBeanNamesForType(Init::class.java).single()
		assertThat(context.getBeanDefinition(initName).scope).isEqualTo("custom")
		val bazName = context.getBeanNamesForType(Baz::class.java).single()
		assertThat(context.getBeanDefinition(bazName).scope).isEqualTo("custom")
	}

	@Test
	fun prototypeAndScopeAreMutuallyExclusive() {
		val registrars = listOf(
			BeanRegistrarDsl({ registerBean<Foo>(name = "foo", prototype = true, scope = "custom") }),
			BeanRegistrarDsl({ registerBean<Foo>(prototype = true, scope = "custom") }),
			BeanRegistrarDsl({ registerBean(name = "foo", prototype = true, scope = "custom") { Foo() } }),
			BeanRegistrarDsl({ registerBean(prototype = true, scope = "custom") { Foo() } })
		)
		assertThat(registrars).allSatisfy({ registrar ->
			val context = AnnotationConfigApplicationContext()
			context.register(registrar)
			assertThatIllegalArgumentException().isThrownBy { context.refresh() }
				.withMessage("'prototype' and 'scope' must not both be specified")
		})
	}

	@Test
	fun containsBean() {
		AnnotationConfigApplicationContext(ContainsBeanRegistrarKotlinConfiguration::class.java)
	}

	class Foo

	data class Bar(val foo: Foo)
	data class Baz(val message: String = "")
	class Init  : InitializingBean {
		var initialized: Boolean = false

		override fun afterPropertiesSet() {
			initialized = true
		}

	}

	@Configuration
	@Import(value = [FooRegistrar::class, BarRegistrar::class])
	internal class MultipleBeanRegistrarsKotlinConfiguration

	private class FooRegistrar : BeanRegistrarDsl({
		registerBean<Foo>()
	})

	private class BarRegistrar : BeanRegistrarDsl({
		registerBean<Bar>()
	})

	@Configuration
	@Import(SampleBeanRegistrar::class)
	internal class BeanRegistrarKotlinConfiguration

	private class SampleBeanRegistrar : BeanRegistrarDsl({
		registerBean<Foo>("foo")
		registerAlias("foo", "fooAlias")
		registerBean(
			name = "bar",
			prototype = true,
			lazyInit = true,
			description = "Custom description") {
			Bar(bean<Foo>())
		}
		profile("baz") {
			registerBean { Baz(env.getRequiredProperty("hello.world")) }
		}
		registerBean<Init>()
	})

	@Configuration
	@Import(GenericBeanRegistrar::class)
	internal class GenericBeanRegistrarKotlinConfiguration

	private class GenericBeanRegistrar : BeanRegistrarDsl({
		registerBean<Supplier<Foo>>(name = "fooSupplier") {
			Supplier<Foo> { Foo() }
		}
	})

	@Configuration
	@Import(ChainedBeanRegistrar::class)
	internal class ChainedBeanRegistrarKotlinConfiguration

	private class ChainedBeanRegistrar : BeanRegistrarDsl({
		register(SampleBeanRegistrar())
	})

	@Configuration
	@Import(ScopedBeanRegistrar::class)
	internal class ScopedBeanRegistrarKotlinConfiguration

	private class ScopedBeanRegistrar : BeanRegistrarDsl({
		registerBean<Foo>(name = "foo", scope = "custom")
		registerBean(name = "bar", scope = "custom") {
			Bar(bean<Foo>())
		}
		registerBean<Init>(scope = "custom")
		registerBean(scope = "custom") { Baz("Hello World!") }
	})

	@Configuration
	@Import(ContainsBeanRegistrar::class)
	internal class ContainsBeanRegistrarKotlinConfiguration

	private class ContainsBeanRegistrar : BeanRegistrarDsl({
		assertThat(containsBean("foo")).isFalse()
		assertThat(containsBean(Foo::class)).isFalse()
		assertThat(containsBean<Foo>()).isFalse()
		registerBean<Foo>("foo")
		assertThat(containsBean("foo")).isTrue()
		assertThat(containsBean(Foo::class)).isTrue()
		assertThat(containsBean<Foo>()).isTrue()
	})
}
