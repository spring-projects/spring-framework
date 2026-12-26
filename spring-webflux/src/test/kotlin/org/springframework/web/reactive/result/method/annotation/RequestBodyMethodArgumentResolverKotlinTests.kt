/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web.reactive.result.method.annotation

import org.junit.jupiter.api.Test
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.core.annotation.SynthesizingMethodParameter
import org.springframework.core.codec.StringDecoder
import org.springframework.http.codec.DecoderHttpMessageReader
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.reactive.BindingContext
import org.springframework.web.server.ServerWebInputException
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest
import org.springframework.web.testfixture.server.MockServerWebExchange
import reactor.test.StepVerifier
import kotlin.reflect.jvm.javaMethod

/**
 * Kotlin test fixture for [RequestBodyMethodArgumentResolver].
 *
 * @author Donghyuk Kang
 */
class RequestBodyMethodArgumentResolverKotlinTests {

	private val resolver = RequestBodyMethodArgumentResolver(
		listOf(DecoderHttpMessageReader(StringDecoder.allMimeTypes())), ReactiveAdapterRegistry.getSharedInstance())

	private val method = RequestBodyMethodArgumentResolverKotlinTests::handle.javaMethod!!

	private val exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/path"))

	@Test
	fun emptyBodyWithNullable() {
		val result = resolver.resolveArgument(SynthesizingMethodParameter(method, 0), BindingContext(), exchange)
		StepVerifier.create(result).expectComplete().verify()
	}

	@Test
	fun emptyBodyWithNonNullable() {
		val result = resolver.resolveArgument(SynthesizingMethodParameter(method, 1), BindingContext(), exchange)
		StepVerifier.create(result).expectError(ServerWebInputException::class.java).verify()
	}

	@Suppress("unused_parameter")
	fun handle(@RequestBody nullable: String?, @RequestBody nonNullable: String) {
	}

}
