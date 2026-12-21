/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

package org.springframework.mail.javamail;

import java.io.OutputStream;

import jakarta.mail.BodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;

import org.springframework.core.io.ByteArrayResource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Tests for {@link MimeMessageHelper}.
 */
class MimeMessageHelperTests {

	private final JavaMailSenderImpl sender = new JavaMailSenderImpl();


	@Test
	void attachmentOnlyMessageCanBeWritten() throws Exception {
		MimeMessage message = this.sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, true);
		helper.setTo("recipient@example.com");
		helper.addAttachment("report.pdf", new ByteArrayResource(new byte[] {1, 2, 3}));

		assertThatNoException().isThrownBy(() -> message.writeTo(OutputStream.nullOutputStream()));

		MimeMultipart root = (MimeMultipart) message.getContent();
		assertThat(root.getContentType()).startsWith("multipart/mixed");
		assertThat(root.getCount()).isEqualTo(1);
		assertThat(root.getBodyPart(0).getFileName()).isEqualTo("report.pdf");
	}

	@Test
	void textAndAttachmentKeepRelatedPartBeforeAttachment() throws Exception {
		MimeMessage message = this.sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, true);
		helper.setTo("recipient@example.com");
		helper.setText("body");
		helper.addAttachment("report.pdf", new ByteArrayResource(new byte[] {1, 2, 3}));

		assertThatNoException().isThrownBy(() -> message.writeTo(OutputStream.nullOutputStream()));

		assertRelatedPartFirstThenAttachment(message);
	}

	@Test
	void attachmentAddedBeforeTextKeepsRelatedPartFirst() throws Exception {
		MimeMessage message = this.sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, true);
		helper.setTo("recipient@example.com");
		helper.addAttachment("report.pdf", new ByteArrayResource(new byte[] {1, 2, 3}));
		helper.setText("body");

		assertThatNoException().isThrownBy(() -> message.writeTo(OutputStream.nullOutputStream()));

		assertRelatedPartFirstThenAttachment(message);
	}

	@Test
	void inlineElementOnlyMessageCanBeWritten() throws Exception {
		MimeMessage message = this.sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, true);
		helper.setTo("recipient@example.com");
		helper.addInline("logo", new ByteArrayResource(new byte[] {1, 2, 3}), "image/png");

		assertThatNoException().isThrownBy(() -> message.writeTo(OutputStream.nullOutputStream()));

		MimeMultipart root = (MimeMultipart) message.getContent();
		assertThat(root.getCount()).isEqualTo(1);
		assertThat(root.getBodyPart(0).getContentType()).startsWith("multipart/related");
	}

	@Test
	void accessingMainMultipartAddsRelatedPartToRoot() throws Exception {
		MimeMessage message = this.sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, true);

		MimeMultipart related = helper.getMimeMultipart();

		assertThat(related.getContentType()).startsWith("multipart/related");
		assertThat(helper.getRootMimeMultipart().getCount()).isEqualTo(1);
		assertThat(helper.getMimeMultipart()).isSameAs(related);
		assertThat(helper.getRootMimeMultipart().getCount()).isEqualTo(1);
	}


	private static void assertRelatedPartFirstThenAttachment(MimeMessage message) throws Exception {
		MimeMultipart root = (MimeMultipart) message.getContent();
		assertThat(root.getContentType()).startsWith("multipart/mixed");
		assertThat(root.getCount()).isEqualTo(2);
		BodyPart first = root.getBodyPart(0);
		assertThat(first.getContentType()).startsWith("multipart/related");
		assertThat(((MimeMultipart) first.getContent()).getCount()).isEqualTo(1);
		assertThat(root.getBodyPart(1).getFileName()).isEqualTo("report.pdf");
	}

}
