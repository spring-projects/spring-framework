/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.result.method.annotation

import org.junit.jupiter.api.Test
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.core.annotation.SynthesizingMethodParameter
import org.springframework.http.MediaType
import org.springframework.http.codec.ServerCodecConfigurer
import org.springframework.http.codec.multipart.Part
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.reactive.BindingContext
import org.springframework.web.server.ServerWebInputException
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest
import org.springframework.web.testfixture.server.MockServerWebExchange
import reactor.test.StepVerifier
import kotlin.reflect.jvm.javaMethod

/**
 * Kotlin test fixture for [RequestPartMethodArgumentResolver].
 *
 * @author Donghyuk Kang
 */
class RequestPartMethodArgumentResolverKotlinTests {

	private val resolver = RequestPartMethodArgumentResolver(
		ServerCodecConfigurer.create().readers, ReactiveAdapterRegistry.getSharedInstance())

	private val method = RequestPartMethodArgumentResolverKotlinTests::handle.javaMethod!!

	private val exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/")
		.contentType(MediaType.parseMediaType("multipart/form-data;boundary=boundary"))
		.body("--boundary\r\nContent-Disposition: form-data; name=\"other\"\r\n\r\nvalue\r\n--boundary--\r\n"))

	@Test
	fun nullablePartNotPresent() {
		val result = resolver.resolveArgument(SynthesizingMethodParameter(method, 0), BindingContext(), exchange)
		StepVerifier.create(result).expectComplete().verify()
	}

	@Test
	fun nonNullablePartNotPresent() {
		val result = resolver.resolveArgument(SynthesizingMethodParameter(method, 1), BindingContext(), exchange)
		StepVerifier.create(result).expectError(ServerWebInputException::class.java).verify()
	}

	@Suppress("unused_parameter")
	fun handle(@RequestPart("file") nullable: Part?, @RequestPart("file") nonNullable: Part) {
	}

}
