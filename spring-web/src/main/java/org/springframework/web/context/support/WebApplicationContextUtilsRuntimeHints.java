/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.context.support;

import org.jspecify.annotations.Nullable;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.util.ClassUtils;

/**
 * {@link RuntimeHintsRegistrar} implementation that registers proxy hints for
 * the request-scoped resolvable dependencies registered by
 * {@link WebApplicationContextUtils#registerWebApplicationScopes}.
 *
 * <p>Such a dependency is injected as a JDK proxy which only implements the
 * declared type of the injection point. Consequently, a dedicated hint is
 * registered for each interface that may be declared at an injection point.
 *
 * @author Sam Brannen
 * @since 7.0.13
 * @see WebApplicationContextUtils#registerWebApplicationScopes
 */
class WebApplicationContextUtilsRuntimeHints implements RuntimeHintsRegistrar {

	private static final String SERVLET_REQUEST_CLASS_NAME = "jakarta.servlet.ServletRequest";

	private static final String[] PROXIED_INTERFACE_NAMES = {
			SERVLET_REQUEST_CLASS_NAME,
			"jakarta.servlet.ServletResponse",
			"jakarta.servlet.http.HttpServletRequest",
			"jakarta.servlet.http.HttpServletResponse",
			"jakarta.servlet.http.HttpSession",
			"org.springframework.web.context.request.WebRequest",
			"org.springframework.web.context.request.NativeWebRequest"
	};


	@Override
	public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
		if (ClassUtils.isPresent(SERVLET_REQUEST_CLASS_NAME, classLoader)) {
			TypeReference reachableType = TypeReference.of(WebApplicationContextUtils.class);
			for (String interfaceName : PROXIED_INTERFACE_NAMES) {
				hints.proxies().registerJdkProxy(builder -> builder.onReachableType(reachableType)
						.proxiedInterfaces(TypeReference.of(interfaceName)));
			}
		}
	}

}
