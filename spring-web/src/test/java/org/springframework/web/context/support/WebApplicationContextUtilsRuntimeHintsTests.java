/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.context.support;

import java.lang.reflect.Proxy;
import java.util.List;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.aot.hint.JdkProxyHint;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.beans.factory.aot.AotServices;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.OverridingClassLoader;
import org.springframework.util.ClassUtils;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.testfixture.servlet.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link WebApplicationContextUtilsRuntimeHints}.
 *
 * @author Sam Brannen
 * @since 7.0.13
 */
class WebApplicationContextUtilsRuntimeHintsTests {

	private final RuntimeHints hints = new RuntimeHints();


	@BeforeEach
	void registerHints() {
		AotServices.factories().load(RuntimeHintsRegistrar.class)
				.forEach(registrar -> registrar.registerHints(this.hints, ClassUtils.getDefaultClassLoader()));
	}


	@ParameterizedTest
	@ValueSource(classes = {ServletRequest.class, ServletResponse.class, HttpServletRequest.class,
			HttpServletResponse.class, HttpSession.class, WebRequest.class, NativeWebRequest.class})
	void proxyHintIsRegistered(Class<?> proxiedInterface) {
		assertThat(RuntimeHintsPredicates.proxies().forInterfaces(proxiedInterface)).accepts(this.hints);
	}

	@Test
	void proxyHintsAreConditionalOnWebApplicationContextUtils() {
		RuntimeHints hints = new RuntimeHints();
		new WebApplicationContextUtilsRuntimeHints().registerHints(hints, ClassUtils.getDefaultClassLoader());

		assertThat(hints.proxies().jdkProxyHints()).hasSize(7)
				.extracting(JdkProxyHint::getReachableType)
				.containsOnly(TypeReference.of(WebApplicationContextUtils.class));
	}

	@Test
	void proxyHintsAreNotRegisteredWithoutServletApi() {
		ClassLoader classLoader = new OverridingClassLoader(getClass().getClassLoader()) {
			@Override
			protected boolean isEligibleForOverriding(String className) {
				return className.startsWith("jakarta.servlet.");
			}
			@Override
			protected Class<?> loadClassForOverriding(String name) throws ClassNotFoundException {
				throw new ClassNotFoundException(name);
			}
		};
		RuntimeHints hints = new RuntimeHints();
		new WebApplicationContextUtilsRuntimeHints().registerHints(hints, classLoader);

		assertThat(hints.proxies().jdkProxyHints()).isEmpty();
	}

	@Test  // gh-37938
	void proxyHintsAreRegisteredForInjectedResolvableDependencies() {
		try (GenericWebApplicationContext context = new GenericWebApplicationContext(new MockServletContext())) {
			RootBeanDefinition beanDefinition = new RootBeanDefinition(RequestScopedDependencies.class);
			beanDefinition.setAutowireMode(AbstractBeanDefinition.AUTOWIRE_CONSTRUCTOR);
			context.registerBeanDefinition("requestScopedDependencies", beanDefinition);
			context.refresh();

			List<Object> dependencies = context.getBean(RequestScopedDependencies.class).dependencies();
			assertThat(dependencies).hasSize(7).allSatisfy(dependency -> {
				assertThat(Proxy.isProxyClass(dependency.getClass())).as("JDK proxy").isTrue();
				assertThat(RuntimeHintsPredicates.proxies().forInterfaces(dependency.getClass().getInterfaces()))
						.accepts(this.hints);
			});
		}
	}


	private static class RequestScopedDependencies {

		private final List<Object> dependencies;

		@SuppressWarnings("unused")
		RequestScopedDependencies(ServletRequest servletRequest, ServletResponse servletResponse,
				HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse,
				HttpSession httpSession, WebRequest webRequest, NativeWebRequest nativeWebRequest) {

			this.dependencies = List.of(servletRequest, servletResponse, httpServletRequest,
					httpServletResponse, httpSession, webRequest, nativeWebRequest);
		}

		List<Object> dependencies() {
			return this.dependencies;
		}
	}

}
