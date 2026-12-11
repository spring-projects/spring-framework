/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.http;

import java.net.URI;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link ProblemDetail}.
 *
 * @author Juergen Hoeller
 * @author Yanming Zhou
 * @author Sukhrob Tokhirov
 */
class ProblemDetailTests {

	@Test
	void equalsAndHashCode() {
		ProblemDetail pd1 = ProblemDetail.forStatus(500);
		ProblemDetail pd2 = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
		ProblemDetail pd3 = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
		ProblemDetail pd4 = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "some detail");

		assertThat(pd1).isEqualTo(pd2);
		assertThat(pd2).isEqualTo(pd1);
		assertThat(pd1.hashCode()).isEqualTo(pd2.hashCode());

		assertThat(pd3).isNotEqualTo(pd4);
		assertThat(pd4).isNotEqualTo(pd3);
		assertThat(pd3.hashCode()).isNotEqualTo(pd4.hashCode());

		assertThat(pd1).isNotEqualTo(pd3);
		assertThat(pd1).isNotEqualTo(pd4);
		assertThat(pd2).isNotEqualTo(pd3);
		assertThat(pd2).isNotEqualTo(pd4);
		assertThat(pd1.hashCode()).isNotEqualTo(pd3.hashCode());
		assertThat(pd1.hashCode()).isNotEqualTo(pd4.hashCode());
	}

	@Test // gh-30294
	void equalsAndHashCodeWithDeserialization() throws Exception {
		ProblemDetail originalDetail = ProblemDetail.forStatus(500);

		ObjectMapper mapper = new ObjectMapper();
		byte[] bytes = mapper.writeValueAsBytes(originalDetail);
		ProblemDetail deserializedDetail = mapper.readValue(bytes, ProblemDetail.class);

		assertThat(originalDetail).isEqualTo(deserializedDetail);
		assertThat(deserializedDetail).isEqualTo(originalDetail);
		assertThat(originalDetail.hashCode()).isEqualTo(deserializedDetail.hashCode());
	}

	@Test
	void forType() {
		ProblemDetail detail = ProblemDetail.forType(OrderProblem.NOT_FOUND);

		assertThat(detail.getType()).isEqualTo(URI.create("https://example.org/problems/order-not-found"));
		assertThat(detail.getTitle()).isEqualTo("Order not found");
		assertThat(detail.getStatus()).isEqualTo(404);
		assertThat(detail.getDetail()).isNull();
		assertThat(detail.getInstance()).isNull();
		assertThat(detail.getProperties()).isNull();
	}

	@Test
	void forTypeWithoutTitle() {
		ProblemDetail detail = ProblemDetail.forType(OrderProblem.ALREADY_CANCELLED);

		assertThat(detail.getType()).isEqualTo(URI.create("https://example.org/problems/order-already-cancelled"));
		assertThat(detail.getTitle()).isEqualTo(HttpStatus.CONFLICT.getReasonPhrase());
		assertThat(detail.getStatus()).isEqualTo(409);
	}

	@Test
	void forTypeWithNonStandardStatus() {
		ProblemDetail detail = ProblemDetail.forType(OrderProblem.CLIENT_CLOSED);

		assertThat(detail.getTitle()).isNull();
		assertThat(detail.getStatus()).isEqualTo(499);
	}

	@Test
	void forTypeCreatesNewInstanceEachTime() {
		ProblemDetail detail1 = ProblemDetail.forType(OrderProblem.NOT_FOUND);
		ProblemDetail detail2 = ProblemDetail.forType(OrderProblem.NOT_FOUND);
		detail2.setDetail("Order 42 not found");

		assertThat(detail1).isNotSameAs(detail2);
		assertThat(detail1.getDetail()).isNull();
	}

	@Test
	@SuppressWarnings("NullAway")
	void forTypeWithNullProblemType() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> ProblemDetail.forType(null))
				.withMessage("ProblemType is required");
	}

	private enum OrderProblem implements ProblemType {

		NOT_FOUND("order-not-found", HttpStatus.NOT_FOUND, "Order not found"),

		ALREADY_CANCELLED("order-already-cancelled", HttpStatus.CONFLICT, null),

		CLIENT_CLOSED("client-closed", HttpStatusCode.valueOf(499), null);

		private final URI type;

		private final HttpStatusCode statusCode;

		private final @Nullable String title;

		OrderProblem(String path, HttpStatusCode statusCode, @Nullable String title) {
			this.type = URI.create("https://example.org/problems/" + path);
			this.statusCode = statusCode;
			this.title = title;
		}

		@Override
		public URI getType() {
			return this.type;
		}

		@Override
		public HttpStatusCode getStatusCode() {
			return this.statusCode;
		}

		@Override
		public @Nullable String getTitle() {
			return this.title;
		}
	}

}
