/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.web;

import java.net.URI;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ProblemType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ErrorResponse}.
 *
 * @author Stephane Nicoll
 * @author Sukhrob Tokhirov
 */
class ErrorResponseTests {

	@Test
	void createWithHttpHeader() {
		ErrorResponse response = ErrorResponse
				.builder(new IllegalStateException(), HttpStatus.BAD_REQUEST, "test")
				.header("header", "value")
				.build();
		assertThat(response.getHeaders().containsHeaderValue("header", "value")).isTrue();
	}

	@Test
	void createWithHttpHeadersConsumer() {
		ErrorResponse response = ErrorResponse.builder(new IllegalStateException(), HttpStatus.BAD_REQUEST, "test")
				.header("header", "value")
				.headers(headers -> {
					headers.add("header", "value2");
					headers.add("another", "value3");
				}).build();
		assertThat(response.getHeaders().get("header")).containsExactly("value", "value2");
		assertThat(response.getHeaders().get("another")).containsExactly("value3");
	}

	@Test
	void createWithProblemType() {
		ErrorResponse response = ErrorResponse
				.builder(new IllegalStateException(), OrderProblem.NOT_FOUND, "Order 42 not found")
				.build();

		ProblemDetail body = response.getBody();
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		assertThat(body.getType()).isEqualTo(OrderProblem.NOT_FOUND.getType());
		assertThat(body.getTitle()).isEqualTo("Order not found");
		assertThat(body.getStatus()).isEqualTo(404);
		assertThat(body.getDetail()).isEqualTo("Order 42 not found");
		assertThat(body.getInstance()).isNull();
	}

	@Test
	void createWithProblemTypeAndCustomizations() {
		URI instance = URI.create("/orders/42");
		ErrorResponse response = ErrorResponse
				.builder(new IllegalStateException(), OrderProblem.NOT_FOUND, "Order 42 not found")
				.title("Custom title")
				.instance(instance)
				.property("orderId", 42)
				.header("header", "value")
				.build();

		ProblemDetail body = response.getBody();
		assertThat(body.getType()).isEqualTo(OrderProblem.NOT_FOUND.getType());
		assertThat(body.getTitle()).isEqualTo("Custom title");
		assertThat(body.getInstance()).isEqualTo(instance);
		assertThat(body.getProperties()).containsEntry("orderId", 42);
		assertThat(response.getHeaders().containsHeaderValue("header", "value")).isTrue();
	}

	@Test
	void createWithProblemTypeAndMessageSource() {
		StaticMessageSource messageSource = new StaticMessageSource();
		messageSource.addMessage("order.notFound", Locale.UK, "Order {0} could not be found");

		ErrorResponse response = ErrorResponse
				.builder(new IllegalStateException(), OrderProblem.NOT_FOUND, "Order 42 not found")
				.detailMessageCode("order.notFound")
				.detailMessageArguments(42)
				.build(messageSource, Locale.UK);

		ProblemDetail body = response.getBody();
		assertThat(body.getType()).isEqualTo(OrderProblem.NOT_FOUND.getType());
		assertThat(body.getTitle()).isEqualTo("Order not found");
		assertThat(body.getDetail()).isEqualTo("Order 42 could not be found");
	}

	@Test
	void createWithProblemTypeUsesExceptionForMessageCodes() {
		ErrorResponse response = ErrorResponse
				.builder(new IllegalStateException(), OrderProblem.NOT_FOUND, "Order 42 not found")
				.build();

		assertThat(response.getTypeMessageCode())
				.isEqualTo(ErrorResponse.getDefaultTypeMessageCode(IllegalStateException.class));
		assertThat(response.getTitleMessageCode())
				.isEqualTo(ErrorResponse.getDefaultTitleMessageCode(IllegalStateException.class));
		assertThat(response.getDetailMessageCode())
				.isEqualTo(ErrorResponse.getDefaultDetailMessageCode(IllegalStateException.class, null));
	}


	private enum OrderProblem implements ProblemType {

		NOT_FOUND;


		@Override
		public URI getType() {
			return URI.create("https://example.org/problems/order-not-found");
		}

		@Override
		public HttpStatusCode getStatusCode() {
			return HttpStatus.NOT_FOUND;
		}

		@Override
		public String getTitle() {
			return "Order not found";
		}
	}

}
