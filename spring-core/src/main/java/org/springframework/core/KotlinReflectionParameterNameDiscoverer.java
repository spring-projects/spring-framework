/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.List;

import kotlin.reflect.KFunction;
import kotlin.reflect.KParameter;
import kotlin.reflect.jvm.ReflectJvmMapping;
import org.jspecify.annotations.Nullable;

/**
 * {@link ParameterNameDiscoverer} implementation which uses Kotlin's reflection
 * facilities for introspecting parameter names.
 *
 * <p>In contrast to {@link StandardReflectionParameterNameDiscoverer}, this
 * discoverer can also determine interface parameter names without requiring Java's
 * {@code -parameters} compiler flag.
 *
 * @author Sebastien Deleuze
 * @since 5.0
 * @see StandardReflectionParameterNameDiscoverer
 * @see DefaultParameterNameDiscoverer
 */
public class KotlinReflectionParameterNameDiscoverer implements ParameterNameDiscoverer {

	@Override
	public @Nullable String @Nullable [] getParameterNames(Method method) {
		if (KotlinDetector.isKotlinType(method.getDeclaringClass())) {
			String[] parameterNames = getJavaParameterNames(method);
			if (parameterNames != null) {
				return parameterNames;
			}
			try {
				KFunction<?> function = ReflectJvmMapping.getKotlinFunction(method);
				return (function != null ? getParameterNames(function.getParameters()) : null);
			}
			catch (UnsupportedOperationException ignored) {
			}
		}
		return null;
	}

	@Override
	public @Nullable String @Nullable [] getParameterNames(Constructor<?> ctor) {
		if (!ctor.getDeclaringClass().isEnum() && KotlinDetector.isKotlinType(ctor.getDeclaringClass())) {
			String[] parameterNames = getJavaParameterNames(ctor);
			if (parameterNames != null) {
				return parameterNames;
			}
			try {
				KFunction<?> function = ReflectJvmMapping.getKotlinFunction(ctor);
				if (function != null) {
					return getParameterNames(function.getParameters());
				}
			}
			catch (UnsupportedOperationException ignored) {
			}
		}
		return null;
	}

	/**
	 * Return the parameter names available via Java reflection, or {@code null} if not
	 * available or if there is any compiler-generated parameter (for example, an outer
	 * instance, an extension receiver or a continuation) which requires Kotlin reflection.
	 */
	private static String @Nullable [] getJavaParameterNames(Executable executable) {
		Parameter[] parameters = executable.getParameters();
		String[] parameterNames = new String[parameters.length];
		for (int i = 0; i < parameters.length; i++) {
			Parameter parameter = parameters[i];
			if (!parameter.isNamePresent() || parameter.isImplicit() || parameter.isSynthetic() ||
					parameter.getName().startsWith("$")) {
				return null;
			}
			parameterNames[i] = parameter.getName();
		}
		return parameterNames;
	}

	private @Nullable String @Nullable [] getParameterNames(List<KParameter> parameters) {
		@Nullable String[] parameterNames = parameters.stream()
				// Extension receivers of extension methods must be included as they appear as normal method parameters in Java
				.filter(p -> KParameter.Kind.VALUE.equals(p.getKind()) || KParameter.Kind.EXTENSION_RECEIVER.equals(p.getKind()))
				// extension receivers are not explicitly named, but require a name for Java interoperability
				// $receiver is not a valid Kotlin identifier, but valid in Java, so it can be used here
				.map(p -> KParameter.Kind.EXTENSION_RECEIVER.equals(p.getKind()) ? "$receiver" : p.getName())
				.toArray(String[]::new);
		for (String parameterName : parameterNames) {
			if (parameterName == null) {
				return null;
			}
		}
		return parameterNames;
	}

}
