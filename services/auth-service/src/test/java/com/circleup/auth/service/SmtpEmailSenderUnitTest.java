package com.circleup.auth.service;

import com.circleup.auth.config.MailProperties;
import com.circleup.auth.exception.EmailDeliveryException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SmtpEmailSenderUnitTest {

	@Mock
	private JavaMailSender javaMailSender;

	@Test
	void smtpSendersBuildVerificationAndResetMessagesCorrectly() {
		MailProperties props = new MailProperties();
		props.setEnabled(true);
		props.setHost("smtp.circleup.example");
		props.setPort(587);
		props.setFrom("no-reply@circleup.example");

		SmtpEmailClient client = new SmtpEmailClient(props, javaMailSender);
		SmtpEmailVerificationSender verifySender = new SmtpEmailVerificationSender(client);
		SmtpPasswordResetEmailSender resetSender = new SmtpPasswordResetEmailSender(client);

		Instant expires = Instant.parse("2026-12-20T00:00:00Z");
		verifySender.sendVerificationEmail("user@circleup.example", "https://app.circleup.example/verify?token=abc", expires);
		resetSender.sendPasswordResetEmail("user@circleup.example", "https://app.circleup.example/reset?token=xyz", expires);

		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(javaMailSender, org.mockito.Mockito.times(2)).send(captor.capture());

		assertThat(captor.getAllValues().get(0).getFrom()).isEqualTo("no-reply@circleup.example");
		assertThat(captor.getAllValues().get(0).getSubject()).contains("Verify");
		assertThat(captor.getAllValues().get(0).getText()).contains("https://app.circleup.example/verify?token=abc");

		assertThat(captor.getAllValues().get(1).getSubject()).contains("Reset");
		assertThat(captor.getAllValues().get(1).getText()).contains("https://app.circleup.example/reset?token=xyz");
	}

	@Test
	void smtpClientWrapsMailExceptionWithoutLeakingCredentials() {
		MailProperties props = new MailProperties();
		props.setEnabled(true);
		props.setHost("smtp.circleup.example");
		props.setPort(587);
		props.setFrom("no-reply@circleup.example");
		props.setPassword("smtp-secret-value");

		doThrow(new MailSendException("auth failed smtp-secret-value"))
				.when(javaMailSender).send(any(SimpleMailMessage.class));

		SmtpEmailClient client = new SmtpEmailClient(props, javaMailSender);

		assertThatThrownBy(() -> client.sendPlainText(
				"user@circleup.example", "Subject", "Body", "password_reset"))
				.isInstanceOf(EmailDeliveryException.class)
				.hasMessageNotContaining("smtp-secret-value");
	}
}
