/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.resilience

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.support.DefaultListableBeanFactory
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.resilience.annotation.RetryAnnotationBeanPostProcessor
import org.springframework.resilience.annotation.Retryable
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kotlin tests for [Retryable] on suspending functions.
 */
class KotlinRetryInterceptorTests {

	private val bean = createBean()

	@Test
	fun `suspending function is retried`() = runBlocking<Unit> {
		assertThat(bean.succeedOnThirdAttempt()).isEqualTo("success")
		assertThat(bean.counter()).isEqualTo(3)
	}

	@Test
	fun `suspending function returning Flow is retried`() = runBlocking<Unit> {
		assertThat(bean.flowSucceedingOnThirdAttempt().toList()).containsExactly("success")
		assertThat(bean.counter()).isEqualTo(3)
	}

	@Test
	fun `suspending function propagates last exception once retries are exhausted`() = runBlocking<Unit> {
		val exception = assertThrows<IOException> { bean.alwaysFail() }
		assertThat(exception).hasMessage("attempt 3")
		assertThat(bean.counter()).isEqualTo(3)
	}

	@Test
	fun `suspending function is not retried for excluded exception`() = runBlocking<Unit> {
		assertThrows<IOException> { bean.failWithExcludedException() }
		assertThat(bean.counter()).isEqualTo(1)
	}

	private fun createBean(): RetryableBean {
		val beanFactory = DefaultListableBeanFactory()
		beanFactory.registerBeanDefinition("bean", RootBeanDefinition(RetryableBean::class.java))
		val postProcessor = RetryAnnotationBeanPostProcessor()
		postProcessor.setBeanFactory(beanFactory)
		beanFactory.addBeanPostProcessor(postProcessor)
		return beanFactory.getBean(RetryableBean::class.java)
	}


	open class RetryableBean {

		private val counter = AtomicInteger()

		open fun counter() = counter.get()

		@Retryable(maxRetries = 2, delay = 1)
		open suspend fun succeedOnThirdAttempt(): String {
			delay(1)
			return attempt(3)
		}

		@Retryable(maxRetries = 2, delay = 1)
		open suspend fun flowSucceedingOnThirdAttempt(): Flow<String> {
			delay(1)
			return flow { emit(attempt(3)) }
		}

		@Retryable(maxRetries = 2, delay = 1)
		open suspend fun alwaysFail(): String {
			delay(1)
			return attempt(Int.MAX_VALUE)
		}

		@Retryable(maxRetries = 2, delay = 1, excludes = [IOException::class])
		open suspend fun failWithExcludedException(): String {
			delay(1)
			return attempt(Int.MAX_VALUE)
		}

		private fun attempt(successfulAttempt: Int): String {
			val attempt = counter.incrementAndGet()
			if (attempt < successfulAttempt) {
				throw IOException("attempt $attempt")
			}
			return "success"
		}
	}
}
