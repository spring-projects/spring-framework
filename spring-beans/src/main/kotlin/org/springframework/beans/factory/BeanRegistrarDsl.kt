/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans.factory

import org.springframework.beans.factory.BeanRegistry.SupplierContext
import org.springframework.core.ParameterizedTypeReference
import org.springframework.core.env.Environment
import kotlin.reflect.KClass

/**
 * Contract for registering programmatically beans.
 *
 * Typically imported with an `@Import` annotation on `@Configuration` classes.
 * ```
 * @Configuration
 * @Import(MyBeanRegistrar::class)
 * class MyConfiguration {
 * }
 * ```
 *
 * In Kotlin, a bean registrar is typically created with a `BeanRegistrarDsl` to register
 * beans programmatically in a concise and flexible way.
 * ```
 * class MyBeanRegistrar : BeanRegistrarDsl({
 * 	   registerBean<Foo>()
 * 	   registerBean(
 *         name = "bar",
 *         prototype = true,
 *         lazyInit = true,
 *         description = "Custom description") {
 *             Bar(bean<Foo>())
 *     }
 *     profile("baz") {
 *         registerBean { Baz("Hello World!") }
 *     }
 * })
 * ```
 *
 * @author Sebastien Deleuze
 * @since 7.0
 */
@BeanRegistrarDslMarker
open class BeanRegistrarDsl(private val init: BeanRegistrarDsl.() -> Unit): BeanRegistrar {

	@PublishedApi
	internal lateinit var registry: BeanRegistry

	/**
	 * The environment that can be used to get the active profile or some properties.
	 */
	lateinit var env: Environment


	/**
	 * Apply the nested block if the given profile expression matches the
	 * active profiles.
	 *
	 * A profile expression may contain a simple profile name (for example
	 * `"production"`) or a compound expression. A compound expression allows
	 * for more complicated profile logic to be expressed, for example
	 * `"production & cloud"`.
	 *
	 * The following operators are supported in profile expressions:
	 *  - `!` - A logical *NOT* of the profile name or compound expression
	 *  - `&` - A logical *AND* of the profile names or compound expressions
	 *  - `|` - A logical *OR* of the profile names or compound expressions
	 *
	 * Please note that the `&` and `|` operators may not be mixed
	 * without using parentheses. For example, `"a & b | c"` is not a valid
	 * expression: it must be expressed as `"(a & b) | c"` or `"a & (b | c)"`.
	 * @param expression the profile expressions to evaluate
	 */
	fun profile(expression: String, init: BeanRegistrarDsl.() -> Unit) {
		if (env.matchesProfiles(expression)) {
			init()
		}
	}

	/**
	 * Register beans using the given [BeanRegistrar].
	 * @param registrar the bean registrar that will be called to register
	 * additional beans
	 */
	fun register(registrar: BeanRegistrar) {
		return registry.register(registrar)
	}

	/**
	 * Given a name, register an alias for it.
	 * @param name the canonical name
	 * @param alias the alias to be registered
	 * @throws IllegalStateException if the alias is already in use
	 * and may not be overridden
	 */
	fun registerAlias(name: String, alias: String) {
		registry.registerAlias(name, alias);
	}

	/**
	 * Register a bean of type [T] which will be instantiated using the
	 * related [resolvable constructor]
	 * [org.springframework.beans.BeanUtils.getResolvableConstructor] if any.
	 * @param T the bean type
	 * @param name the name of the bean
	 * @param autowirable set whether this bean is a candidate for getting
	 * autowired into some other bean
	 * @param backgroundInit set whether this bean allows for instantiation
	 * on a background thread
	 * @param description a human-readable description of this bean
	 * @param fallback set whether this bean is a fallback autowire candidate
	 * @param infrastructure set whether this bean has an infrastructure role,
	 * meaning it has no relevance to the end-user
	 * @param lazyInit set whether this bean is lazily initialized
	 * @param order the sort order of this bean
	 * @param primary set whether this bean is a primary autowire candidate
	 * @param prototype set whether this bean has a prototype scope, cannot be
	 * combined with [scope]
	 * @param scope set a custom scope for this bean, cannot be combined with
	 * [prototype]
	 * @throws IllegalArgumentException if both [prototype] and [scope] are specified
	 */
	inline fun <reified T : Any> registerBean(name: String,
											  autowirable: Boolean = true,
											  backgroundInit: Boolean = false,
											  description: String? = null,
											  fallback: Boolean = false,
											  infrastructure: Boolean = false,
											  lazyInit: Boolean = false,
											  order: Int? = null,
											  primary: Boolean = false,
											  prototype: Boolean = false,
											  scope: String? = null) {

		require(!prototype || scope == null) { "'prototype' and 'scope' must not both be specified" }
		val customizer: (BeanRegistry.Spec<T>) -> Unit = {
			if (!autowirable) {
				it.notAutowirable()
			}
			if (backgroundInit) {
				it.backgroundInit()
			}
			if (description != null) {
				it.description(description)
			}
			if (fallback) {
				it.fallback()
			}
			if (infrastructure) {
				it.infrastructure()
			}
			if (lazyInit) {
				it.lazyInit()
			}
			if (order != null) {
				it.order(order)
			}
			if (primary) {
				it.primary()
			}
			if (prototype) {
				it.prototype()
			}
			if (scope != null) {
				it.scope(scope)
			}
		}
		registry.registerBean(name, object: ParameterizedTypeReference<T>() {}, customizer)
	}

	/**
	 * Register a bean of type [T] which will be instantiated using the
	 * related [resolvable constructor]
	 * [org.springframework.beans.BeanUtils.getResolvableConstructor]
	 * if any.
	 * @param T the bean type
	 * @param autowirable set whether this bean is a candidate for getting
	 * autowired into some other bean
	 * @param backgroundInit set whether this bean allows for instantiation
	 * on a background thread
	 * @param description a human-readable description of this bean
	 * @param fallback set whether this bean is a fallback autowire candidate
	 * @param infrastructure set whether this bean has an infrastructure role,
	 * meaning it has no relevance to the end-user
	 * @param lazyInit set whether this bean is lazily initialized
	 * @param order the sort order of this bean
	 * @param primary set whether this bean is a primary autowire candidate
	 * @param prototype set whether this bean has a prototype scope, cannot be
	 * combined with [scope]
	 * @param scope set a custom scope for this bean, cannot be combined with
	 * [prototype]
	 * @return the generated bean name
	 * @throws IllegalArgumentException if both [prototype] and [scope] are specified
	 */
	inline fun <reified T : Any> registerBean(autowirable: Boolean = true,
											  backgroundInit: Boolean = false,
											  description: String? = null,
											  fallback: Boolean = false,
											  infrastructure: Boolean = false,
											  lazyInit: Boolean = false,
											  order: Int? = null,
											  primary: Boolean = false,
											  prototype: Boolean = false,
											  scope: String? = null): String {

		require(!prototype || scope == null) { "'prototype' and 'scope' must not both be specified" }
		val customizer: (BeanRegistry.Spec<T>) -> Unit = {
			if (!autowirable) {
				it.notAutowirable()
			}
			if (backgroundInit) {
				it.backgroundInit()
			}
			if (description != null) {
				it.description(description)
			}
			if (fallback) {
				it.fallback()
			}
			if (infrastructure) {
				it.infrastructure()
			}
			if (lazyInit) {
				it.lazyInit()
			}
			if (order != null) {
				it.order(order)
			}
			if (primary) {
				it.primary()
			}
			if (prototype) {
				it.prototype()
			}
			if (scope != null) {
				it.scope(scope)
			}
		}
		return registry.registerBean(object: ParameterizedTypeReference<T>() {}, customizer)
	}

	/**
	 * Register a bean of type [T] which will be instantiated using the
	 * provided [supplier].
	 * @param T the bean type
	 * @param name the name of the bean
	 * @param autowirable set whether this bean is a candidate for getting
	 * autowired into some other bean
	 * @param backgroundInit set whether this bean allows for instantiation
	 * on a background thread
	 * @param description a human-readable description of this bean
	 * @param fallback set whether this bean is a fallback autowire candidate
	 * @param infrastructure set whether this bean has an infrastructure role,
	 * meaning it has no relevance to the end-user
	 * @param lazyInit set whether this bean is lazily initialized
	 * @param order the sort order of this bean
	 * @param primary set whether this bean is a primary autowire candidate
	 * @param prototype set whether this bean has a prototype scope, cannot be
	 * combined with [scope]
	 * @param scope set a custom scope for this bean, cannot be combined with
	 * [prototype]
	 * @param supplier the supplier to construct a bean instance
	 * @throws IllegalArgumentException if both [prototype] and [scope] are specified
	 */
	inline fun <reified T : Any> registerBean(name: String,
											  autowirable: Boolean = true,
											  backgroundInit: Boolean = false,
											  description: String? = null,
											  fallback: Boolean = false,
											  infrastructure: Boolean = false,
											  lazyInit: Boolean = false,
											  order: Int? = null,
											  primary: Boolean = false,
											  prototype: Boolean = false,
											  scope: String? = null,
											  crossinline supplier: (SupplierContextDsl<T>.() -> T)) {

		require(!prototype || scope == null) { "'prototype' and 'scope' must not both be specified" }
		val customizer: (BeanRegistry.Spec<T>) -> Unit = {
			if (!autowirable) {
				it.notAutowirable()
			}
			if (backgroundInit) {
				it.backgroundInit()
			}
			if (description != null) {
				it.description(description)
			}
			if (fallback) {
				it.fallback()
			}
			if (infrastructure) {
				it.infrastructure()
			}
			if (lazyInit) {
				it.lazyInit()
			}
			if (order != null) {
				it.order(order)
			}
			if (primary) {
				it.primary()
			}
			if (prototype) {
				it.prototype()
			}
			if (scope != null) {
				it.scope(scope)
			}
			it.supplier {
				SupplierContextDsl<T>(it, env).supplier()
			}
		}
		registry.registerBean(name, object: ParameterizedTypeReference<T>() {}, customizer)
	}

	/**
	 * Register a bean of type [T] which will be instantiated using the
	 * provided [supplier].
	 * @param T the bean type
	 * @param autowirable set whether this bean is a candidate for getting
	 * autowired into some other bean
	 * @param backgroundInit set whether this bean allows for instantiation
	 * on a background thread
	 * @param description a human-readable description of this bean
	 * @param fallback set whether this bean is a fallback autowire candidate
	 * @param infrastructure set whether this bean has an infrastructure role,
	 * meaning it has no relevance to the end-user
	 * @param lazyInit set whether this bean is lazily initialized
	 * @param order the sort order of this bean
	 * @param primary set whether this bean is a primary autowire candidate
	 * @param prototype set whether this bean has a prototype scope, cannot be
	 * combined with [scope]
	 * @param scope set a custom scope for this bean, cannot be combined with
	 * [prototype]
	 * @param supplier the supplier to construct a bean instance
	 * @throws IllegalArgumentException if both [prototype] and [scope] are specified
	 */
	inline fun <reified T : Any> registerBean(autowirable: Boolean = true,
											  backgroundInit: Boolean = false,
											  description: String? = null,
											  fallback: Boolean = false,
											  infrastructure: Boolean = false,
											  lazyInit: Boolean = false,
											  order: Int? = null,
											  primary: Boolean = false,
											  prototype: Boolean = false,
											  scope: String? = null,
											  crossinline supplier: (SupplierContextDsl<T>.() -> T)): String {

		require(!prototype || scope == null) { "'prototype' and 'scope' must not both be specified" }
		val customizer: (BeanRegistry.Spec<T>) -> Unit = {
			if (!autowirable) {
				it.notAutowirable()
			}
			if (backgroundInit) {
				it.backgroundInit()
			}
			if (description != null) {
				it.description(description)
			}
			if (infrastructure) {
				it.infrastructure()
			}
			if (fallback) {
				it.fallback()
			}
			if (lazyInit) {
				it.lazyInit()
			}
			if (order != null) {
				it.order(order)
			}
			if (primary) {
				it.primary()
			}
			if (prototype) {
				it.prototype()
			}
			if (scope != null) {
				it.scope(scope)
			}
			it.supplier {
				SupplierContextDsl<T>(it, env).supplier()
			}
		}
		return registry.registerBean(object: ParameterizedTypeReference<T>() {}, customizer)
	}

	/**
	 * Determine whether a bean of the given name is already registered.
	 * @param name the name of the bean
	 * @since 7.1
	 */
	fun containsBean(name: String): Boolean = registry.containsBean(name)

	/**
	 * Determine whether a bean of the given type is already registered.
	 * @param beanType the type of the bean
	 * @since 7.1
	 */
	fun containsBean(beanType: KClass<*>): Boolean = registry.containsBean(beanType.java)

	/**
	 * Determine whether a bean of the given type is already registered.
	 * @param T the type of the bean
	 * @since 7.1
	 */
	inline fun <reified T : Any> containsBean(): Boolean =
		registry.containsBean(object: ParameterizedTypeReference<T>() {})


	/**
	 * Context available from the bean instance supplier designed to give access
	 * to bean dependencies.
	 */
	@BeanRegistrarDslMarker
	open class SupplierContextDsl<T>(@PublishedApi internal val context: SupplierContext, val env: Environment) {

		/**
		 * Return the bean instance that uniquely matches the given object type,
		 * and potentially the name if provided, if any.
		 * @param T the bean type
		 * @param name the name of the bean
		 */
		inline fun <reified T : Any> bean(name: String? = null) : T = when (name) {
			null -> beanProvider<T>().getObject()
			else -> context.bean(name, T::class.java)
		}

		/**
		 * Return a provider for the specified bean, allowing for lazy on-demand
		 * retrieval of instances, including availability and uniqueness options.
		 * @param T type the bean must match; can be an interface or superclass
		 * @return a corresponding provider handle
		 */
		inline fun <reified T : Any> beanProvider() : ObjectProvider<T> =
			context.beanProvider(object : ParameterizedTypeReference<T>() {})
	}

	override fun register(registry: BeanRegistry, env: Environment) {
		this.registry = registry
		this.env = env
		init()
	}

}

@DslMarker
internal annotation class BeanRegistrarDslMarker
