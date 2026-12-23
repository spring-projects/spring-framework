/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.test.web.support

import com.jayway.jsonpath.Configuration
import com.jayway.jsonpath.spi.json.JacksonJsonProvider
import com.jayway.jsonpath.spi.mapper.JacksonMappingProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import org.springframework.util.LinkedMultiValueMap
import java.util.function.Consumer

/**
 * Kotlin tests checking that nullable values are exposed as such to the consumers
 * of the assertions shared by `WebTestClient` and `RestTestClient`.
 *
 * Consumers are explicitly typed on purpose: passing a consumer of nullable values
 * does not compile if the assertion method declares a consumer of non-null ones.
 *
 * @author Sébastien Deleuze
 */
class AssertionsNullnessKotlinTests {

	private val stringConsumer = Consumer<String?> { assertThat(it).isNull() }

	private val listConsumer = Consumer<List<String>?> { assertThat(it).isNull() }


	@Test
	fun `Header value and values`() {
		val assertions = TestHeaderAssertions()
		assertions.value("foo", stringConsumer)
		assertions.values("foo", listConsumer)
	}

	@Test
	fun `Cookie path and domain`() {
		val assertions = TestCookieAssertions()
		assertions.path("foo", stringConsumer)
		assertions.domain("foo", stringConsumer)
	}

	@Test
	fun `JSONPath value`() {
		val assertions = TestJsonPathAssertions()
		assertions.value<String>(stringConsumer)
		assertions.value(String::class.java, stringConsumer)
		assertions.value(object : ParameterizedTypeReference<String>() {}, stringConsumer)
	}


	private class TestHeaderAssertions : AbstractHeaderAssertions<Unit, Unit>(Unit, Unit) {

		override fun getResponseHeaders() = HttpHeaders()

		override fun assertWithDiagnostics(assertion: Runnable) = assertion.run()
	}


	private class TestCookieAssertions : AbstractCookieAssertions<Unit, Unit>(Unit, Unit) {

		override fun getResponseCookies() = LinkedMultiValueMap<String, ResponseCookie>().apply {
			add("foo", ResponseCookie.from("foo", "bar").build())
		}

		override fun assertWithDiagnostics(assertion: Runnable) = assertion.run()
	}


	private class TestJsonPathAssertions : AbstractJsonPathAssertions<Unit>(Unit, """{"name": null}""", "$.name",
		Configuration.builder()
			.jsonProvider(JacksonJsonProvider())
			.mappingProvider(JacksonMappingProvider())
			.build())

}
