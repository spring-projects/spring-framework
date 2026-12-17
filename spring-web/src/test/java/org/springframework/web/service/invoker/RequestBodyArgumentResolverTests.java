/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.service.invoker;

import java.lang.reflect.TypeVariable;
import java.util.List;
import java.util.Optional;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Mono;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests for {@link RequestBodyArgumentResolver}.
 *
 * @author Rossen Stoyanchev
 * @author Olga Maciaszek-Sharma
 */
@SuppressWarnings({"DataFlowIssue", "OptionalAssignedToNull"})
class RequestBodyArgumentResolverTests {

	private final TestReactorExchangeAdapter client = new TestReactorExchangeAdapter();

	private final Service service =
			HttpServiceProxyFactory.builderFor(this.client).build().createClient(Service.class);


	@Test
	void stringBody() {
		String body = "bodyValue";
		this.service.execute(body);

		assertThat(getBodyValue()).isEqualTo(body);
		assertThat(getBodyValueType()).isEqualTo(new ParameterizedTypeReference<String>() {});
		assertThat(getPublisherBody()).isNull();
	}

	@Test
	void monoBody() {
		Mono<String> bodyMono = Mono.just("bodyValue");
		this.service.executeMono(bodyMono);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isSameAs(bodyMono);
		assertThat(getBodyElementType()).isEqualTo(new ParameterizedTypeReference<String>() {});
	}

	@Test
	@SuppressWarnings("unchecked")
	void singleBody() {
		String bodyValue = "bodyValue";
		this.service.executeSingle(Single.just(bodyValue));

		assertThat(getBodyValue()).isNull();
		assertThat(getBodyElementType()).isEqualTo(new ParameterizedTypeReference<String>() {});

		Publisher<?> body = getPublisherBody();
		assertThat(body).isNotNull();
		assertThat(((Mono<String>) body).block()).isEqualTo(bodyValue);
	}

	@Test  // gh-37897
	void listBodyWithGenericType() {
		initClient(StringBodyService.class).executeList(List.of("bodyValue"));

		assertThat(getBodyValueType()).isEqualTo(new ParameterizedTypeReference<List<String>>() {});
	}

	@Test  // gh-37897
	void monoBodyWithGenericType() {
		initClient(StringBodyService.class).executeMono(Mono.just("bodyValue"));

		assertThat(getBodyElementType()).isEqualTo(new ParameterizedTypeReference<String>() {});
	}

	@Test  // gh-37897
	void bodyWithMethodLevelTypeVariable() {
		initClient(StringBodyService.class).executeMethodLevel("bodyValue");

		assertThat(getBodyValue()).isEqualTo("bodyValue");
		assertThat(getBodyValueType()).isNotNull();
		assertThat(getBodyValueType().getType()).isInstanceOfSatisfying(TypeVariable.class,
				typeVariable -> assertThat(typeVariable.getName()).isEqualTo("M"));
	}

	@Test
	void monoVoid() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> this.service.executeMonoVoid(Mono.empty()))
				.withMessage("Async type for @RequestBody should produce value(s)");
	}

	@Test
	void completable() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> this.service.executeCompletable(Completable.complete()))
				.withMessage("Async type for @RequestBody should produce value(s)");
	}

	@Test
	void notRequestBody() {
		assertThatIllegalStateException()
				.isThrownBy(() -> this.service.executeNotRequestBody("value"))
				.withMessage("Could not resolve parameter [0] in " +
						"public abstract void org.springframework.web.service.invoker." +
						"RequestBodyArgumentResolverTests$Service.executeNotRequestBody(java.lang.String): " +
						"No suitable resolver");
	}

	@Test
	void nullRequestBody() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> this.service.execute(null))
				.withMessage("RequestBody is required");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> this.service.executeMono(null))
				.withMessage("RequestBody is required");
	}

	@Test
	void nullRequestBodyWithNullable() {
		this.service.executeNullable(null);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();

		this.service.executeNullableMono(null);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();
	}

	@Test
	void nullRequestBodyWithNotRequired() {
		this.service.executeNotRequired(null);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();

		this.service.executeNotRequiredMono(null);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();
	}

	@Test
	void nullRequestBodyWithOptional() {
		this.service.executeOptional(null);

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();
	}

	@Test
	void emptyOptionalRequestBody() {
		this.service.executeOptional(Optional.empty());

		assertThat(getBodyValue()).isNull();
		assertThat(getPublisherBody()).isNull();
	}

	@Test
	void optionalStringBody() {
		String body = "bodyValue";
		this.service.executeOptional(Optional.of(body));

		assertThat(getBodyValue()).isEqualTo(body);
		assertThat(getPublisherBody()).isNull();
	}


	private <S> S initClient(Class<S> serviceType) {
		return HttpServiceProxyFactory.builderFor(this.client).build().createClient(serviceType);
	}

	private @Nullable Object getBodyValue() {
		return getReactiveRequestValues().getBodyValue();
	}

	private @Nullable ParameterizedTypeReference<?> getBodyValueType() {
		return getReactiveRequestValues().getBodyValueType();
	}

	private @Nullable Publisher<?> getPublisherBody() {
		return getReactiveRequestValues().getBodyPublisher();
	}

	private @Nullable ParameterizedTypeReference<?> getBodyElementType() {
		return getReactiveRequestValues().getBodyPublisherElementType();
	}

	private ReactiveHttpRequestValues getReactiveRequestValues() {
		return (ReactiveHttpRequestValues) this.client.getRequestValues();
	}


	@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
	private interface Service {

		@GetExchange
		void execute(@RequestBody String body);

		@GetExchange
		void executeNullable(@Nullable @RequestBody String body);

		@GetExchange
		void executeNotRequired(@RequestBody(required = false) String body);

		@GetExchange
		void executeOptional(@RequestBody Optional<String> body);

		@GetExchange
		void executeMono(@RequestBody Mono<String> body);

		@GetExchange
		void executeNullableMono(@Nullable @RequestBody Mono<String> body);

		@GetExchange
		void executeNotRequiredMono(@RequestBody(required = false) Mono<String> body);

		@GetExchange
		void executeSingle(@RequestBody Single<String> body);

		@GetExchange
		void executeMonoVoid(@RequestBody Mono<Void> body);

		@GetExchange
		void executeCompletable(@RequestBody Completable body);

		@GetExchange
		void executeNotRequestBody(String body);
	}



	private interface GenericBodyService<T> {

		@GetExchange
		void executeList(@RequestBody List<T> body);

		@GetExchange
		void executeMono(@RequestBody Mono<T> body);

		@GetExchange
		<M> void executeMethodLevel(@RequestBody M body);
	}


	private interface StringBodyService extends GenericBodyService<String> {
	}

}
