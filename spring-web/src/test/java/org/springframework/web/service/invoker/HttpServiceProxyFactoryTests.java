/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.service.invoker;

import java.util.concurrent.atomic.AtomicBoolean;

import org.aopalliance.intercept.MethodInterceptor;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.service.annotation.GetExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link HttpServiceProxyFactory}.
 *
 * @author Rossen Stoyanchev
 */
class HttpServiceProxyFactoryTests {

	@Test
	void httpExchangeAdapterDecorator() {

		HttpServiceProxyFactory factory = HttpServiceProxyFactory.builderFor(mock(HttpExchangeAdapter.class))
				.exchangeAdapterDecorator(TestDecorator::new)
				.build();

		Service service = factory.createClient(Service.class);
		assertThat(service.execute()).isEqualTo("decorated");
	}

	@Test
	void proxyFactoryCustomizer() {
		var interceptor = (MethodInterceptor) invocation -> "intercepted";
		var proxyFactory = HttpServiceProxyFactory.builderFor(mock(HttpExchangeAdapter.class))
				.proxyFactoryCustomizer((factory, serviceType) -> factory.addAdvice(0, interceptor))
				.build();

		String result = proxyFactory.createClient(Service.class).execute();

		assertThat(result).isEqualTo("intercepted");
	}

	@Test  // gh-37601
	void requestValuesProcessorAddedAfterBuildDoesNotAffectFactory() {
		var builder = HttpServiceProxyFactory.builderFor(mock(HttpExchangeAdapter.class));
		var factory = builder.build();

		var processorInvoked = new AtomicBoolean();
		builder.httpRequestValuesProcessor((method, parameters, arguments, requestValues) ->
				processorInvoked.set(true));

		factory.createClient(Service.class).execute();
		assertThat(processorInvoked).isFalse();

		var newFactory = builder.build();
		newFactory.createClient(Service.class).execute();
		assertThat(processorInvoked).isTrue();
	}

	@Test  // gh-37601
	void proxyFactoryCustomizerAddedAfterBuildDoesNotAffectFactory() {
		var builder = HttpServiceProxyFactory.builderFor(mock(HttpExchangeAdapter.class))
				.exchangeAdapterDecorator(TestDecorator::new);
		var factory = builder.build();

		var interceptor = (MethodInterceptor) invocation -> "intercepted";
		builder.proxyFactoryCustomizer((proxyFactory, serviceType) ->
				proxyFactory.addAdvice(0, interceptor));

		assertThat(factory.createClient(Service.class).execute()).isEqualTo("decorated");

		var newFactory = builder.build();
		assertThat(newFactory.createClient(Service.class).execute()).isEqualTo("intercepted");
	}

	@Test
	void objectMethodsOnProxy() {
		var factory = HttpServiceProxyFactory.builderFor(mock(HttpExchangeAdapter.class)).build();
		Service service = factory.createClient(Service.class);

		assertThat(service.toString()).isEqualTo("HTTP service proxy for [" + Service.class.getName() + "]");
		assertThat(service.equals(service)).isTrue();
		assertThat(service.equals(factory.createClient(Service.class))).isFalse();
		assertThat(service.hashCode()).isEqualTo(service.hashCode());
	}


	private interface Service {

		@GetExchange
		String execute();
	}


	private static class TestDecorator extends HttpExchangeAdapterDecorator {

		public TestDecorator(HttpExchangeAdapter delegate) {
			super(delegate);
		}

		@SuppressWarnings("unchecked")
		@Override
		public <T> @Nullable T exchangeForBody(HttpRequestValues values, ParameterizedTypeReference<T> bodyType) {
			return (T) "decorated";
		}
	}

}
