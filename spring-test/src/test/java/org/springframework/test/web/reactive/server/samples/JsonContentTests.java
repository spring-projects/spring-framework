/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.test.web.reactive.server.samples;

import java.net.URI;

import org.hamcrest.MatcherAssert;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.containsString;

/**
 * Samples of tests using {@link WebTestClient} with serialized JSON content.
 *
 * @author Rossen Stoyanchev
 * @author Sam Brannen
 * @since 5.0
 */
class JsonContentTests {

	private final WebTestClient client = WebTestClient.bindToController(new PersonController()).build();


	@Test
	void jsonContentWithDefaultLenientMode() {
		this.client.get().uri("/persons")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectBody().json("""
						[
							{"firstName":"Jane"},
							{"firstName":"Jason"},
							{"firstName":"John"}
						]
						""");
	}

	@Test
	void jsonContentWithStrictMode() {
		this.client.get().uri("/persons")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectBody().json("""
						[
							{"firstName":"Jane", "lastName":"Williams"},
							{"firstName":"Jason","lastName":"Johnson"},
							{"firstName":"John", "lastName":"Smith"}
						]
						""",
						JsonCompareMode.STRICT);
	}

	@Test
	void jsonContentWithStrictModeAndMissingAttributes() {
		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> this.client.get().uri("/persons")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectBody().json("""
						[
							{"firstName":"Jane"},
							{"firstName":"Jason"},
							{"firstName":"John"}
						]
						""",
						JsonCompareMode.STRICT)
		);
	}

	@Test
	void jsonPathIsEqualTo() {
		this.client.get().uri("/persons")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$[0].firstName").isEqualTo("Jane")
				.jsonPath("$[1].firstName").isEqualTo("Jason")
				.jsonPath("$[2].firstName").isEqualTo("John");
	}

	@Test
	void jsonPathMatches() {
		this.client.get().uri("/persons/John/Smith")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.firstName").value(String.class, v -> MatcherAssert.assertThat(v, containsString("oh")));
	}

	@Test
	void jsonPathWithTargetTypeAndNullValue() {
		this.client.get().uri("/persons/anonymous")
				.accept(MediaType.APPLICATION_JSON)
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.firstName").value(String.class, name -> assertThat(name).isNull())
				.jsonPath("$.firstName").value(new ParameterizedTypeReference<String>() {},
						name -> assertThat(name).isNull());
	}

	@Test
	void postJsonContent() {
		this.client.post().uri("/persons")
				.contentType(MediaType.APPLICATION_JSON)
				.bodyValue("""
						{"firstName":"John", "lastName":"Smith"}
						""")
				.exchange()
				.expectStatus().isCreated()
				.expectBody().isEmpty();
	}


	@RestController
	@RequestMapping("/persons")
	static class PersonController {

		@GetMapping
		Flux<Person> getPersons() {
			return Flux.just(new Person("Jane", "Williams"), new Person("Jason", "Johnson"), new Person("John", "Smith"));
		}

		@GetMapping("/anonymous")
		Person getAnonymousPerson() {
			return new Person(null, null);
		}

		@GetMapping("/{firstName}/{lastName}")
		Person getPerson(@PathVariable String firstName, @PathVariable String lastName) {
			return new Person(firstName, lastName);
		}

		@PostMapping
		ResponseEntity<String> savePerson(@RequestBody Person person) {
			return ResponseEntity.created(URI.create(String.format("/persons/%s/%s", person.getFirstName(), person.getLastName()))).build();
		}
	}

	static class Person {
		private String firstName;
		private String lastName;

		public Person() {
		}

		public Person(String firstName, String lastName) {
			this.firstName = firstName;
			this.lastName = lastName;
		}

		public String getFirstName() {
			return this.firstName;
		}

		public String getLastName() {
			return this.lastName;
		}
	}

}
