/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.docs.testing.resttestclient.multipart

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.http.converter.multipart.FilePart
import org.springframework.http.converter.multipart.FormFieldPart
import org.springframework.http.converter.multipart.Part
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.client.expectBody
import org.springframework.util.MultiValueMap

class MultipartTests {

	lateinit var client: RestTestClient

	@Test
	fun multipart() {
		// tag::multipart[]
		client.get().uri("/upload")
			.accept(MediaType.MULTIPART_FORM_DATA)
			.exchange()
			.expectStatus().isOk()
			.expectBody<MultiValueMap<String, Part>>()
			.value { result ->
				val field = result?.getFirst("fieldPart")
				assertThat(field).isInstanceOfSatisfying(FormFieldPart::class.java) { formField ->
					assertThat(formField.value()).isEqualTo("fieldValue")
				}
				val file = result?.getFirst("filePart")
				assertThat(file).isInstanceOfSatisfying(FilePart::class.java) { filePart ->
					assertThat(filePart.filename()).isEqualTo("logo.png")
				}
			}
		// end::multipart[]
	}
}
