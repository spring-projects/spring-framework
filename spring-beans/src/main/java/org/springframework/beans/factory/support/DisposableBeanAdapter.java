/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.beans.factory.support;

import java.io.Serializable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.config.DestructionAwareBeanPostProcessor;
import org.springframework.core.ReactiveAdapter;
import org.springframework.core.ReactiveAdapterRegistry;
import org.springframework.util.Assert;
import org.springframework.util.ClassUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

/**
 * Adapter that implements the {@link DisposableBean} and {@link Runnable}
 * interfaces performing various destruction steps on a given bean instance:
 * <ul>
 * <li>DestructionAwareBeanPostProcessors;
 * <li>the bean implementing DisposableBean itself;
 * <li>a custom destroy method specified on the bean definition.
 * </ul>
 *
 * @author Juergen Hoeller
 * @author Costin Leau
 * @author Stephane Nicoll
 * @author Sam Brannen
 * @author Sebastien Deleuze
 * @since 2.0
 * @see AbstractBeanFactory
 * @see org.springframework.beans.factory.DisposableBean
 * @see org.springframework.beans.factory.config.DestructionAwareBeanPostProcessor
 * @see AbstractBeanDefinition#getDestroyMethodNames()
 */
@SuppressWarnings("serial")
class DisposableBeanAdapter implements DisposableBean, Runnable, Serializable {

	private static final String DESTROY_METHOD_NAME = "destroy";

	private static final String CLOSE_METHOD_NAME = "close";

	private static final String SHUTDOWN_METHOD_NAME = "shutdown";


	private static final boolean REACTIVE_STREAMS_PRESENT = ClassUtils.isPresent(
			"org.reactivestreams.Publisher", DisposableBeanAdapter.class.getClassLoader());

	private static final Log logger = LogFactory.getLog(DisposableBeanAdapter.class);


	private final Object bean;

	private final String beanName;

	private final boolean nonPublicAccessAllowed;

	private final boolean invokeDisposableBean;

	private final String @Nullable [] aotDestroyMethodNames;

	private transient @Nullable Method @Nullable [] aotDestroyMethods;

	private boolean invokeAutoCloseable;

	private String @Nullable [] destroyMethodNames;

	private transient Method @Nullable [] destroyMethods;

	private final @Nullable List<DestructionAwareBeanPostProcessor> beanPostProcessors;


	/**
	 * Create a new DisposableBeanAdapter for the given bean.
	 * @param bean the bean instance (never {@code null})
	 * @param beanName the name of the bean
	 * @param beanDefinition the merged bean definition
	 * @param postProcessors the List of BeanPostProcessors
	 * (potentially DestructionAwareBeanPostProcessor), if any
	 */
	public DisposableBeanAdapter(Object bean, String beanName, RootBeanDefinition beanDefinition,
			List<DestructionAwareBeanPostProcessor> postProcessors) {

		Assert.notNull(bean, "Disposable bean must not be null");
		this.bean = bean;
		this.beanName = beanName;
		this.nonPublicAccessAllowed = beanDefinition.isNonPublicAccessAllowed();
		boolean disposableBean = (bean instanceof DisposableBean &&
				!beanDefinition.hasAnyExternallyManagedDestroyMethod(DESTROY_METHOD_NAME));

		List<String> annotatedNames = beanDefinition.getAotDestroyMethodNames();
		this.invokeDisposableBean = disposableBean && !annotatedNames.contains(DESTROY_METHOD_NAME);
		this.aotDestroyMethodNames = (annotatedNames.isEmpty() ? null :
				annotatedNames.stream()
						.filter(name -> !beanDefinition.isExternallyManagedDestroyMethod(name))
						.toArray(String[]::new));
		if (this.aotDestroyMethodNames != null) {
			this.aotDestroyMethods = new Method[this.aotDestroyMethodNames.length];
			for (int i = 0; i < this.aotDestroyMethodNames.length; i++) {
				String methodName = this.aotDestroyMethodNames[i];
				if (!isDisposableBeanMethod(methodName) && !isAutoCloseableMethod(methodName)) {
					this.aotDestroyMethods[i] = resolveDestroyMethod(methodName, beanDefinition);
				}
			}
		}

		String[] destroyMethodNames = (annotatedNames.isEmpty() ?
				inferDestroyMethodsIfNecessary(bean.getClass(), beanDefinition) :
				RootBeanDefinition.mergeAotMethodNames(annotatedNames, beanDefinition.getDestroyMethodNames()));
		if (!ObjectUtils.isEmpty(destroyMethodNames) &&
				!(disposableBean && DESTROY_METHOD_NAME.equals(destroyMethodNames[0])) &&
				!beanDefinition.hasAnyExternallyManagedDestroyMethod(destroyMethodNames[0])) {

			boolean close = (bean instanceof AutoCloseable && CLOSE_METHOD_NAME.equals(destroyMethodNames[0]));
			this.invokeAutoCloseable = (close && annotatedNames.isEmpty());
			if (!close && destroyMethodNames.length > annotatedNames.size()) {
				this.destroyMethodNames = Arrays.copyOfRange(destroyMethodNames,
						annotatedNames.size(), destroyMethodNames.length);
				this.destroyMethods = determineDestroyMethods(this.destroyMethodNames, beanDefinition);
			}
		}

		this.beanPostProcessors = filterPostProcessors(postProcessors, bean);
	}

	/**
	 * Create a new DisposableBeanAdapter for the given bean.
	 * @param bean the bean instance (never {@code null})
	 * @param postProcessors the List of BeanPostProcessors
	 * (potentially DestructionAwareBeanPostProcessor), if any
	 */
	public DisposableBeanAdapter(Object bean, List<DestructionAwareBeanPostProcessor> postProcessors) {
		Assert.notNull(bean, "Disposable bean must not be null");
		this.bean = bean;
		this.beanName = bean.getClass().getName();
		this.nonPublicAccessAllowed = true;
		this.invokeDisposableBean = (this.bean instanceof DisposableBean);
		this.aotDestroyMethodNames = null;
		this.beanPostProcessors = filterPostProcessors(postProcessors, bean);
	}

	/**
	 * Create a new DisposableBeanAdapter for the given bean.
	 */
	private DisposableBeanAdapter(Object bean, String beanName, boolean nonPublicAccessAllowed,
			boolean invokeDisposableBean, boolean invokeAutoCloseable, String @Nullable [] aotDestroyMethodNames,
			String @Nullable [] destroyMethodNames,
			@Nullable List<DestructionAwareBeanPostProcessor> postProcessors) {

		this.bean = bean;
		this.beanName = beanName;
		this.nonPublicAccessAllowed = nonPublicAccessAllowed;
		this.invokeDisposableBean = invokeDisposableBean;
		this.invokeAutoCloseable = invokeAutoCloseable;
		this.aotDestroyMethodNames = aotDestroyMethodNames;
		this.destroyMethodNames = destroyMethodNames;
		this.beanPostProcessors = postProcessors;
	}


	@Override
	public void run() {
		destroy();
	}

	@Override
	public void destroy() {
		if (!CollectionUtils.isEmpty(this.beanPostProcessors)) {
			for (DestructionAwareBeanPostProcessor processor : this.beanPostProcessors) {
				processor.postProcessBeforeDestruction(this.bean, this.beanName);
			}
		}

		invokeAotDestroyMethods();

		if (this.invokeDisposableBean) {
			invokeDisposableBean();
		}

		if (this.invokeAutoCloseable) {
			invokeClose();
		}
		invokeDestroyMethods(this.destroyMethods, this.destroyMethodNames);
	}

	private void invokeAotDestroyMethods() {
		if (this.aotDestroyMethodNames != null) {
			for (int i = 0; i < this.aotDestroyMethodNames.length; i++) {
				String methodName = this.aotDestroyMethodNames[i];
				if (isDisposableBeanMethod(methodName)) {
					if (!invokeDisposableBean()) {
						break;
					}
				}
				else if (isAutoCloseableMethod(methodName)) {
					if (!invokeClose()) {
						break;
					}
				}
				else if (this.aotDestroyMethods == null) {
					invokeCustomDestroyMethodIfPresent(methodName);
				}
				else {
					Method method = this.aotDestroyMethods[i];
					if (method != null) {
						invokeCustomDestroyMethod(method);
					}
				}
			}
		}
	}

	private boolean isDisposableBeanMethod(String methodName) {
		return (DESTROY_METHOD_NAME.equals(methodName) && this.bean instanceof DisposableBean);
	}

	private boolean isAutoCloseableMethod(String methodName) {
		return (CLOSE_METHOD_NAME.equals(methodName) && this.bean instanceof AutoCloseable);
	}

	private boolean invokeDisposableBean() {
		if (logger.isTraceEnabled()) {
			logger.trace("Invoking destroy() on bean with name '" + this.beanName + "'");
		}
		try {
			((DisposableBean) this.bean).destroy();
			return true;
		}
		catch (Throwable ex) {
			if (logger.isWarnEnabled()) {
				String msg = "Invocation of destroy method failed on bean with name '" + this.beanName + "'";
				if (logger.isDebugEnabled()) {
					// Log at warn level like below but add the exception stacktrace only with debug level
					logger.warn(msg, ex);
				}
				else {
					logger.warn(msg + ": " + ex);
				}
			}
			return false;
		}
	}

	private boolean invokeClose() {
		if (logger.isTraceEnabled()) {
			logger.trace("Invoking close() on bean with name '" + this.beanName + "'");
		}
		try {
			((AutoCloseable) this.bean).close();
			return true;
		}
		catch (Throwable ex) {
			if (logger.isWarnEnabled()) {
				String msg = "Invocation of close method failed on bean with name '" + this.beanName + "'";
				if (logger.isDebugEnabled()) {
					// Log the exception stacktrace only with debug level
					logger.warn(msg, ex);
				}
				else {
					logger.warn(msg + ": " + ex);
				}
			}
			return false;
		}
	}

	private Method[] determineDestroyMethods(String[] methodNames, RootBeanDefinition beanDefinition) {
		List<Method> methods = new ArrayList<>(methodNames.length);
		for (String methodName : methodNames) {
			Method method = resolveDestroyMethod(methodName, beanDefinition);
			if (method != null) {
				methods.add(method);
			}
		}
		return methods.toArray(Method[]::new);
	}

	private @Nullable Method resolveDestroyMethod(String methodName, RootBeanDefinition beanDefinition) {
		Method method = determineDestroyMethod(methodName);
		if (method == null) {
			if (beanDefinition.isEnforceDestroyMethod()) {
				throw new BeanDefinitionValidationException("Could not find a destroy method named '" +
						methodName + "' on bean with name '" + this.beanName + "'");
			}
			return null;
		}

		Class<?>[] parameterTypes = method.getParameterTypes();
		if (parameterTypes.length > 1) {
			throw new BeanDefinitionValidationException("Method '" + methodName + "' of bean '" +
					this.beanName + "' has more than one parameter - not supported as destroy method");
		}
		if (parameterTypes.length == 1 && boolean.class != parameterTypes[0]) {
			throw new BeanDefinitionValidationException("Method '" + methodName + "' of bean '" +
					this.beanName + "' has a non-boolean parameter - not supported as destroy method");
		}
		return ClassUtils.getPubliclyAccessibleMethodIfPossible(method, this.bean.getClass());
	}

	private void invokeDestroyMethods(Method @Nullable [] methods, String @Nullable [] methodNames) {
		if (methods != null) {
			for (Method destroyMethod : methods) {
				invokeCustomDestroyMethod(destroyMethod);
			}
		}
		else if (methodNames != null) {
			for (String methodName : methodNames) {
				invokeCustomDestroyMethodIfPresent(methodName);
			}
		}
	}

	private void invokeCustomDestroyMethodIfPresent(String methodName) {
		Method method = determineDestroyMethod(methodName);
		if (method != null) {
			invokeCustomDestroyMethod(ClassUtils.getPubliclyAccessibleMethodIfPossible(method, this.bean.getClass()));
		}
	}


	private @Nullable Method determineDestroyMethod(String destroyMethodName) {
		try {
			Class<?> beanClass = this.bean.getClass();
			MethodDescriptor descriptor = MethodDescriptor.create(this.beanName, beanClass, destroyMethodName);
			String methodName = descriptor.methodName();

			Method destroyMethod = findDestroyMethod(descriptor.declaringClass(), methodName);
			if (destroyMethod != null) {
				return destroyMethod;
			}
			for (Class<?> beanInterface : ClassUtils.getAllInterfacesForClass(beanClass)) {
				destroyMethod = findDestroyMethod(beanInterface, methodName);
				if (destroyMethod != null) {
					return destroyMethod;
				}
			}
			return null;
		}
		catch (IllegalArgumentException ex) {
			throw new BeanDefinitionValidationException("Could not find unique destroy method on bean with name '" +
					this.beanName + ": " + ex.getMessage());
		}
	}

	private @Nullable Method findDestroyMethod(Class<?> clazz, String name) {
		return (this.nonPublicAccessAllowed ?
				BeanUtils.findMethodWithMinimalParameters(clazz, name) :
				BeanUtils.findMethodWithMinimalParameters(clazz.getMethods(), name));
	}

	/**
	 * Invoke the specified custom destroy method on the given bean.
	 * <p>This implementation invokes a no-arg method if found, else checking
	 * for a method with a single boolean argument (passing in "true",
	 * assuming a "force" parameter), else logging an error.
	 */
	private void invokeCustomDestroyMethod(Method destroyMethod) {
		if (logger.isTraceEnabled()) {
			logger.trace("Invoking custom destroy method '" + destroyMethod.getName() +
					"' on bean with name '" + this.beanName + "': " + destroyMethod);
		}

		int paramCount = destroyMethod.getParameterCount();
		Object[] args = new Object[paramCount];
		if (paramCount == 1) {
			args[0] = Boolean.TRUE;
		}

		try {
			ReflectionUtils.makeAccessible(destroyMethod);
			Object returnValue = destroyMethod.invoke(this.bean, args);

			if (returnValue == null) {
				// Regular case: a void method
				logDestroyMethodCompletion(destroyMethod, false);
			}
			else if (returnValue instanceof Future<?> future) {
				// An async task: await its completion.
				future.get();
				logDestroyMethodCompletion(destroyMethod, true);
			}
			else if (!REACTIVE_STREAMS_PRESENT || !new ReactiveDestroyMethodHandler().await(destroyMethod, returnValue)) {
				if (logger.isDebugEnabled()) {
					logger.debug("Unknown return value type from custom destroy method '" + destroyMethod.getName() +
							"' on bean with name '" + this.beanName + "': " + returnValue.getClass());
				}
			}
		}
		catch (InvocationTargetException | ExecutionException ex) {
			logDestroyMethodException(destroyMethod, ex.getCause());
		}
		catch (Throwable ex) {
			if (logger.isWarnEnabled()) {
				logger.warn("Failed to invoke custom destroy method '" + destroyMethod.getName() +
						"' on bean with name '" + this.beanName + "'", ex);
			}
		}
	}

	void logDestroyMethodException(Method destroyMethod, @Nullable Throwable ex) {
		if (logger.isWarnEnabled()) {
			String msg = "Custom destroy method '" + destroyMethod.getName() + "' on bean with name '" +
					this.beanName + "' propagated an exception";
			if (logger.isDebugEnabled()) {
				// Log at warn level like below but add the exception stacktrace only with debug level
				logger.warn(msg, ex);
			}
			else {
				logger.warn(msg + ": " + ex);
			}
		}
	}

	void logDestroyMethodCompletion(Method destroyMethod, boolean async) {
		if (logger.isDebugEnabled()) {
			logger.debug("Custom destroy method '" + destroyMethod.getName() +
					"' on bean with name '" + this.beanName + "' completed" + (async ? " asynchronously" : ""));
		}
	}


	/**
	 * Serializes a copy of the state of this class,
	 * filtering out non-serializable BeanPostProcessors.
	 */
	protected Object writeReplace() {
		List<DestructionAwareBeanPostProcessor> serializablePostProcessors = null;
		if (this.beanPostProcessors != null) {
			serializablePostProcessors = new ArrayList<>();
			for (DestructionAwareBeanPostProcessor postProcessor : this.beanPostProcessors) {
				if (postProcessor instanceof Serializable) {
					serializablePostProcessors.add(postProcessor);
				}
			}
		}
		return new DisposableBeanAdapter(
				this.bean, this.beanName, this.nonPublicAccessAllowed, this.invokeDisposableBean,
				this.invokeAutoCloseable, this.aotDestroyMethodNames, this.destroyMethodNames,
				serializablePostProcessors);
	}


	/**
	 * Check whether the given bean has any kind of destroy method to call.
	 * @param bean the bean instance
	 * @param beanDefinition the corresponding bean definition
	 */
	public static boolean hasDestroyMethod(Object bean, RootBeanDefinition beanDefinition) {
		return (bean instanceof DisposableBean ||
				!beanDefinition.getAotDestroyMethodNames().isEmpty() ||
				inferDestroyMethodsIfNecessary(bean.getClass(), beanDefinition) != null);
	}


	/**
	 * If the current value of the given beanDefinition's "destroyMethodName" property is
	 * {@link AbstractBeanDefinition#INFER_METHOD}, then attempt to infer a destroy method.
	 * Candidate methods are currently limited to public, no-arg methods named "close" or
	 * "shutdown" (whether declared locally or inherited). The given BeanDefinition's
	 * "destroyMethodName" is updated to be null if no such method is found, otherwise set
	 * to the name of the inferred method. This constant serves as the default for the
	 * {@code @Bean#destroyMethod} attribute and the value of the constant may also be
	 * used in XML within the {@code <bean destroy-method="">} or {@code
	 * <beans default-destroy-method="">} attributes.
	 * <p>Also processes the {@link java.io.Closeable} and {@link java.lang.AutoCloseable}
	 * interfaces, reflectively calling the "close" method on implementing beans as well.
	 */
	static String @Nullable [] inferDestroyMethodsIfNecessary(Class<?> target, RootBeanDefinition beanDefinition) {
		String[] destroyMethodNames = beanDefinition.getDestroyMethodNames();
		if (destroyMethodNames != null && destroyMethodNames.length > 1) {
			return destroyMethodNames;
		}
		return inferDestroyMethodIfNecessary(target, beanDefinition, null);
	}

	static String @Nullable [] inferAotDestroyMethodsIfNecessary(Class<?> target, RootBeanDefinition beanDefinition,
			String[] destroyMethodNames) {

		return (destroyMethodNames.length > 1 ? destroyMethodNames :
				inferDestroyMethodIfNecessary(target, beanDefinition, destroyMethodNames[0]));
	}

	private static String @Nullable [] inferDestroyMethodIfNecessary(Class<?> target, RootBeanDefinition beanDefinition,
			@Nullable String annotatedMethodName) {

		String destroyMethodName = beanDefinition.resolvedDestroyMethodName;
		if (destroyMethodName == null) {
			destroyMethodName = (annotatedMethodName != null ? annotatedMethodName : beanDefinition.getDestroyMethodName());
			boolean autoCloseable = AutoCloseable.class.isAssignableFrom(target);
			boolean executorService = ExecutorService.class.isAssignableFrom(target);
			if (AbstractBeanDefinition.INFER_METHOD.equals(destroyMethodName) ||
					(destroyMethodName == null && (autoCloseable || executorService))) {
				// Only perform destroy method inference in case of the bean
				// not explicitly implementing the DisposableBean interface
				destroyMethodName = null;
				if (!(DisposableBean.class.isAssignableFrom(target))) {
					if (executorService) {
						destroyMethodName = SHUTDOWN_METHOD_NAME;
						try {
							// On JDK 19+, avoid the ExecutorService-level AutoCloseable default implementation
							// which awaits task termination for 1 day, even for delayed tasks such as cron jobs.
							// Custom close() implementations in ExecutorService subclasses are still accepted.
							if (target.getMethod(CLOSE_METHOD_NAME).getDeclaringClass() != ExecutorService.class) {
								destroyMethodName = CLOSE_METHOD_NAME;
							}
						}
						catch (NoSuchMethodException ex) {
							// Ignore - stick with shutdown()
						}
					}
					else if (autoCloseable) {
						destroyMethodName = CLOSE_METHOD_NAME;
					}
					else {
						try {
							destroyMethodName = target.getMethod(CLOSE_METHOD_NAME).getName();
						}
						catch (NoSuchMethodException ex) {
							try {
								destroyMethodName = target.getMethod(SHUTDOWN_METHOD_NAME).getName();
							}
							catch (NoSuchMethodException ex2) {
								// no candidate destroy method found
							}
						}
					}
				}
			}
			beanDefinition.resolvedDestroyMethodName = (destroyMethodName != null ? destroyMethodName : "");
		}
		return (StringUtils.hasLength(destroyMethodName) ? new String[] {destroyMethodName} : null);
	}

	/**
	 * Check whether the given bean has destruction-aware post-processors applying to it.
	 * @param bean the bean instance
	 * @param postProcessors the post-processor candidates
	 */
	public static boolean hasApplicableProcessors(Object bean, List<DestructionAwareBeanPostProcessor> postProcessors) {
		if (!CollectionUtils.isEmpty(postProcessors)) {
			for (DestructionAwareBeanPostProcessor processor : postProcessors) {
				if (processor.requiresDestruction(bean)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Search for all DestructionAwareBeanPostProcessors in the List.
	 * @param processors the List to search
	 * @return the filtered List of DestructionAwareBeanPostProcessors
	 */
	private static @Nullable List<DestructionAwareBeanPostProcessor> filterPostProcessors(
			List<DestructionAwareBeanPostProcessor> processors, Object bean) {

		List<DestructionAwareBeanPostProcessor> filteredPostProcessors = null;
		if (!CollectionUtils.isEmpty(processors)) {
			filteredPostProcessors = new ArrayList<>(processors.size());
			for (DestructionAwareBeanPostProcessor processor : processors) {
				if (processor.requiresDestruction(bean)) {
					filteredPostProcessors.add(processor);
				}
			}
		}
		return filteredPostProcessors;
	}


	/**
	 * Inner class to avoid a hard dependency on the Reactive Streams API at runtime.
	 */
	private class ReactiveDestroyMethodHandler {

		public boolean await(Method destroyMethod, Object returnValue) throws InterruptedException {
			ReactiveAdapter adapter = ReactiveAdapterRegistry.getSharedInstance().getAdapter(returnValue.getClass());
			if (adapter != null) {
				CountDownLatch latch = new CountDownLatch(1);
				adapter.toPublisher(returnValue).subscribe(new DestroyMethodSubscriber(destroyMethod, latch));
				latch.await();
				return true;
			}
			return false;
		}
	}


	/**
	 * Reactive Streams Subscriber for destroy method completion.
	 */
	private class DestroyMethodSubscriber implements Subscriber<Object> {

		private final Method destroyMethod;

		private final CountDownLatch latch;

		public DestroyMethodSubscriber(Method destroyMethod, CountDownLatch latch) {
			this.destroyMethod = destroyMethod;
			this.latch = latch;
		}

		@Override
		public void onSubscribe(Subscription s) {
			s.request(Integer.MAX_VALUE);
		}

		@Override
		public void onNext(Object o) {
		}

		@Override
		public void onError(Throwable t) {
			this.latch.countDown();
			logDestroyMethodException(this.destroyMethod, t);
		}

		@Override
		public void onComplete() {
			this.latch.countDown();
			logDestroyMethodCompletion(this.destroyMethod, true);
		}
	}

}
