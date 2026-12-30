/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.function.client.support;


import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.xml.bind.annotation.XmlRootElement;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.client.ApiVersionInserter;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import org.springframework.web.testfixture.servlet.MockMultipartFile;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriBuilderFactory;

import static org.assertj.core.api.Assertions.assertThat;


/**
 * Integration tests for {@link HttpServiceProxyFactory HTTP Service proxy}
 * with {@link WebClientAdapter} connecting to {@link MockWebServer}.
 *
 * @author Rossen Stoyanchev
 * @author Olga Maciaszek-Sharma
 */
class WebClientAdapterTests {

	private static final String ANOTHER_SERVER_RESPONSE_BODY = "Hello Spring 2!";

	private MockWebServer server;

	private MockWebServer anotherServer;


	@BeforeEach
	void setUp() throws IOException {
		this.server = new MockWebServer();
		this.server.start();
		this.anotherServer = anotherServer();
		this.anotherServer.start();
	}

	@SuppressWarnings("ConstantConditions")
	@AfterEach
	void shutdown() {
		if (this.server != null) {
			this.server.close();
		}

		if (this.anotherServer != null) {
			this.anotherServer.close();
		}
	}


	@Test
	void greeting() {
		prepareResponse(builder -> builder.setHeader("Content-Type", "text/plain").body("Hello Spring!"));

		StepVerifier.create(initService(Service.class).getGreeting())
				.expectNext("Hello Spring!")
				.expectComplete()
				.verify(Duration.ofSeconds(5));
	}

	@Test
	void greetingWithRequestAttribute() {
		Map<String, Object> attributes = new HashMap<>();

		WebClient webClient = WebClient.builder()
				.baseUrl(this.server.url("/").toString())
				.filter((request, next) -> {
					attributes.putAll(request.attributes());
					return next.exchange(request);
				})
				.build();

		prepareResponse(response -> response.setHeader("Content-Type", "text/plain").body("Hello Spring!"));

		StepVerifier.create(initService(webClient, Service.class).getGreetingWithAttribute("myAttributeValue"))
				.expectNext("Hello Spring!")
				.expectComplete()
				.verify(Duration.ofSeconds(5));

		assertThat(attributes).containsEntry("myAttribute", "myAttributeValue");
	}

	@Test // gh-36514
	void greetingWithDefaultApiVersion() throws InterruptedException {
		prepareResponse(builder -> builder.setHeader("Content-Type", "text/plain").body("Hello Spring 2!"));

		WebClient webClient = WebClient.builder()
				.baseUrl(this.server.url("/").toString())
				.defaultApiVersion("1.0")
				.apiVersionInserter(ApiVersionInserter.useHeader("X-Version"))
				.build();

		StepVerifier.create(initService(webClient, Service.class).getGreeting())
				.expectNext("Hello Spring 2!")
				.expectComplete()
				.verify(Duration.ofSeconds(5));

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getHeaders().get("X-Version")).isEqualTo("1.0");
	}

	@Test // see gh-36326
	void getBodyWithGenericReturnType() {
		prepareResponse(r -> r.setHeader("Content-Type", "application/json").body("{\"name\":\"Karl\"}"));
		Person person = initService(PersonClient.class).getBody();

		assertThat(person.getName()).isEqualTo("Karl");
	}


	@Test // see gh-36326
	void getEntityWithGenericReturnType() {
		prepareResponse(r -> r.setHeader("Content-Type", "application/json").body("{\"name\":\"Karl\"}"));
		ResponseEntity<Person> entity = initService(PersonClient.class).getEntity();

		assertThat(entity.getBody().getName()).isEqualTo("Karl");
	}

	@Test  // gh-37897
	void postPublisherBodyWithGenericType() throws Exception {
		prepareResponse(r -> r.code(200));
		initService(AnimalClient.class).postPublisherBody(Mono.just(List.of(new Cat("Tom")))).block(Duration.ofSeconds(5));

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getBody().utf8()).isEqualTo("[{\"@type\":\"cat\",\"name\":\"Tom\"}]");
	}

	@Test  // gh-37897
	void postPublisherPartWithGenericType() throws Exception {
		prepareResponse(r -> r.code(200));
		initService(AnimalClient.class).postPublisherPart(Mono.just(List.of(new Cat("Tom")))).block(Duration.ofSeconds(5));

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getBody().utf8()).contains("[{\"@type\":\"cat\",\"name\":\"Tom\"}]");
	}

	@Test // gh-29624
	void uri() throws Exception {
		String expectedBody = "hello";
		prepareResponse(response -> response.code(200).body(expectedBody));

		URI dynamicUri = this.server.url("/greeting/123").uri();
		String actualBody = initService(Service.class).getGreetingById(dynamicUri, "456");

		assertThat(actualBody).isEqualTo(expectedBody);
		assertThat(this.server.takeRequest().getUrl().uri()).isEqualTo(dynamicUri);
	}

	@Test
	void formData() throws Exception {
		prepareResponse(response -> response.code(201));

		MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
		map.add("param1", "value 1");
		map.add("param2", "value 2");

		initService(Service.class).postForm(map);

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getHeaders().get("Content-Type")).isEqualTo("application/x-www-form-urlencoded");
		assertThat(request.getBody().utf8()).isEqualTo("param1=value+1&param2=value+2");
	}

	@Test  // gh-37956
	void formDataWithCharset() throws Exception {
		prepareResponse(response -> response.code(201));

		initService(Service.class).postFormWithCharset("valu\u00e9 1");

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getHeaders().get("Content-Type")).isEqualTo("application/x-www-form-urlencoded;charset=UTF-8");
		assertThat(request.getTarget()).isEqualTo("/form");
		assertThat(request.getBody().utf8()).isEqualTo("param1=valu%C3%A9+1");
	}

	@Test // gh-30342
	void multipart() throws InterruptedException {
		prepareResponse(response -> response.code(201));
		String fileName = "testFileName";
		String originalFileName = "originalTestFileName";
		MultipartFile file = new MockMultipartFile(
				fileName, originalFileName, MediaType.APPLICATION_JSON_VALUE, "test".getBytes());

		initService(Service.class).postMultipart(file, "test2");

		RecordedRequest request = this.server.takeRequest();
		assertThat(request.getHeaders().get("Content-Type")).startsWith("multipart/form-data;boundary=");
		assertThat(request.getBody().utf8())
				.containsSubsequence("Content-Disposition: form-data; name=\"file\"; filename=\"originalTestFileName\"",
						"Content-Type: application/json", "Content-Length: 4", "test",
						"Content-Disposition: form-data; name=\"anotherPart\"",
						"Content-Type: text/plain;charset=UTF-8", "Content-Length: 5", "test2");
	}

	@Test // gh-34793
	void postSet() throws InterruptedException {
		prepareResponse(response -> response.code(201));

		Set<Person> persons = new LinkedHashSet<>();
		persons.add(new Person("John"));
		persons.add(new Person("Richard"));

		initService(Service.class).postPersonSet(persons);

		RecordedRequest request = server.takeRequest();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getTarget()).isEqualTo("/persons");
		assertThat(request.getBody().utf8()).isEqualTo("[{\"name\":\"John\"},{\"name\":\"Richard\"}]");
	}

	@Test // gh-36078
	void postObject() throws InterruptedException {
		prepareResponse(response -> response.code(201));

		WebClient webClient = WebClient.builder()
				.baseUrl(this.server.url("/").toString())
				.defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_XML_VALUE)
				.build();

		initService(webClient, Service.class).postObject(new Person("John"));

		RecordedRequest request = server.takeRequest();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getTarget()).isEqualTo("/object");
		assertThat(request.getBody().utf8()).isEqualTo(
				"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><person><name>John</name></person>");
	}

	@Test
	void uriBuilderFactory() throws Exception {
		String ignoredResponseBody = "hello";
		prepareResponse(response -> response.code(200).body(ignoredResponseBody));
		UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

		String actualBody = initService(Service.class).getWithUriBuilderFactory(factory);

		assertThat(actualBody).isEqualTo(ANOTHER_SERVER_RESPONSE_BODY);
		assertThat(this.anotherServer.takeRequest().getTarget()).isEqualTo("/greeting");
		assertThat(this.server.getRequestCount()).isEqualTo(0);
	}

	@Test
	void uriBuilderFactoryWithPathVariableAndRequestParam() throws Exception {
		String ignoredResponseBody = "hello";
		prepareResponse(response -> response.code(200).body(ignoredResponseBody));
		UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

		String actualBody = initService(Service.class).getWithUriBuilderFactory(factory, "123", "test");

		assertThat(actualBody).isEqualTo(ANOTHER_SERVER_RESPONSE_BODY);
		assertThat(this.anotherServer.takeRequest().getTarget()).isEqualTo("/greeting/123?param=test");
		assertThat(this.server.getRequestCount()).isEqualTo(0);
	}

	@Test
	void ignoredUriBuilderFactory() throws Exception {
		String expectedResponseBody = "hello";
		prepareResponse(response -> response.code(200).body(expectedResponseBody));
		URI dynamicUri = this.server.url("/greeting/123").uri();
		UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

		String actualBody = initService(Service.class).getWithIgnoredUriBuilderFactory(dynamicUri, factory);

		assertThat(actualBody).isEqualTo(expectedResponseBody);
		assertThat(this.server.takeRequest().getUrl().uri()).isEqualTo(dynamicUri);
		assertThat(this.anotherServer.getRequestCount()).isEqualTo(0);
	}

	@Test
	void handleNotFoundException() {
		MockResponse response = new MockResponse.Builder().code(404).build();
		this.server.enqueue(response);
		this.server.enqueue(response);

		WebClientAdapter clientAdapter = WebClientAdapter.create(
				WebClient.builder().baseUrl(this.server.url("/").toString()).build());

		HttpServiceProxyFactory proxyFactory = HttpServiceProxyFactory.builderFor(clientAdapter)
				.exchangeAdapterDecorator(NotFoundWebClientAdapterDecorator::new)
				.build();

		Service service = proxyFactory.createClient(Service.class);

		StepVerifier.create(service.getGreeting()).verifyComplete();

		StepVerifier.create(service.getGreetingEntity())
				.consumeNextWith(entity -> {
					assertThat(entity.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
					assertThat(entity.getBody()).isNull();
				})
				.verifyComplete();
	}


	private static MockWebServer anotherServer() {
		MockWebServer anotherServer = new MockWebServer();
		MockResponse response = new MockResponse.Builder()
				.setHeader("Content-Type", "text/plain")
				.body(ANOTHER_SERVER_RESPONSE_BODY)
				.build();
		anotherServer.enqueue(response);
		return anotherServer;
	}

	private <S> S initService(Class<S> serviceType) {
		WebClient webClient = WebClient.builder().baseUrl(this.server.url("/").toString()).build();
		return initService(webClient, serviceType);
	}

	private <S> S initService(WebClient webClient, Class<S> serviceType) {
		WebClientAdapter adapter = WebClientAdapter.create(webClient);
		return HttpServiceProxyFactory.builderFor(adapter).build().createClient(serviceType);
	}

	private void prepareResponse(Function<MockResponse.Builder, MockResponse.Builder> f) {
		MockResponse.Builder builder = new MockResponse.Builder();
		this.server.enqueue(f.apply(builder).build());
	}


	private interface Service {

		@GetExchange("/greeting")
		Mono<String> getGreeting();

		@GetExchange("/greeting")
		Mono<String> getGreetingWithAttribute(@RequestAttribute String myAttribute);

		@GetExchange("/greetings/{id}")
		String getGreetingById(@Nullable URI uri, @PathVariable String id);

		@GetExchange("/greeting")
		Mono<ResponseEntity<String>> getGreetingEntity();

		@PostExchange(contentType = "application/x-www-form-urlencoded")
		void postForm(@RequestParam MultiValueMap<String, String> params);

		@PostExchange(url = "/form", contentType = "application/x-www-form-urlencoded;charset=UTF-8")
		void postFormWithCharset(@RequestParam String param1);

		@PostExchange
		void postMultipart(MultipartFile file, @RequestPart String anotherPart);

		@PostExchange("/persons")
		void postPersonSet(@RequestBody Set<Person> set);

		@PostExchange("/object")
		void postObject(@RequestBody Object object);

		@GetExchange("/greeting")
		String getWithUriBuilderFactory(UriBuilderFactory uriBuilderFactory);

		@GetExchange("/greeting/{id}")
		String getWithUriBuilderFactory(
				UriBuilderFactory uriBuilderFactory, @PathVariable String id, @RequestParam String param);

		@GetExchange("/greeting")
		String getWithIgnoredUriBuilderFactory(URI uri, UriBuilderFactory uriBuilderFactory);
	}


	@XmlRootElement
	static final class Person {

		private String name;

		public Person() {
		}

		Person(String name) {
			this.name = name;
		}

		public String getName() {
			return this.name;
		}

		public void setName(String name) {
			this.name = name;
		}
	}


	private interface BaseClient<T> {

		@GetExchange
		T getBody();

		@GetExchange
		ResponseEntity<T> getEntity();
	}


	private interface PersonClient extends BaseClient<Person> {
	}


	@JsonTypeInfo(use = JsonTypeInfo.Id.NAME)
	@JsonSubTypes(@JsonSubTypes.Type(value = Cat.class, name = "cat"))
	interface Animal {
	}


	record Cat(String name) implements Animal {
	}


	private interface GenericClient<T> {

		@PostExchange("/animals")
		Mono<Void> postPublisherBody(@RequestBody Mono<List<T>> body);

		@PostExchange("/animals")
		Mono<Void> postPublisherPart(@RequestPart("animals") Mono<List<T>> animals);
	}


	private interface AnimalClient extends GenericClient<Animal> {
	}

}
