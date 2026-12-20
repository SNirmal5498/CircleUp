package com.circleup.auth.service;

import com.circleup.auth.config.MailProperties;
import com.circleup.auth.exception.EmailDeliveryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/**
 * Sends plain-text authentication emails over SMTP when {@code circleup.mail.enabled=true}
 * without logging credentials, recipient addresses, or sensitive token URLs.
 */
@Component
@ConditionalOnProperty(prefix = "circleup.mail", name = "enabled", havingValue = "true")
public class SmtpEmailClient {

	private static final Logger log = LoggerFactory.getLogger(SmtpEmailClient.class);

	private final MailProperties properties;
	private final JavaMailSender mailSender;

	@Autowired
	public SmtpEmailClient(MailProperties properties) {
		this(properties, createMailSender(properties));
	}

	SmtpEmailClient(MailProperties properties, JavaMailSender mailSender) {
		this.properties = properties;
		this.mailSender = mailSender;
	}

	public void sendPlainText(String recipientEmail, String subject, String body, String purpose) {
		validateRuntimeConfig();

		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(properties.getFrom().trim());
		message.setTo(recipientEmail);
		message.setSubject(subject);
		message.setText(body);

		try {
			mailSender.send(message);
		} catch (MailException ex) {
			log.error("SMTP delivery failed for purpose={} ({})", purpose, ex.getClass().getSimpleName());
			throw new EmailDeliveryException("Email delivery failed. Please try again later.");
		}
	}

	private void validateRuntimeConfig() {
		if (properties.getHost() == null || properties.getHost().isBlank()
				|| properties.getFrom() == null || properties.getFrom().isBlank()
				|| properties.getPort() <= 0) {
			throw new EmailDeliveryException(
					"Email delivery provider is not properly configured. Please try again later."
			);
		}
	}

	private static JavaMailSender createMailSender(MailProperties properties) {
		JavaMailSenderImpl sender = new JavaMailSenderImpl();
		sender.setHost(properties.getHost() != null ? properties.getHost().trim() : "");
		sender.setPort(properties.getPort());
		if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
			sender.setUsername(properties.getUsername());
		}
		if (properties.getPassword() != null && !properties.getPassword().isBlank()) {
			sender.setPassword(properties.getPassword());
		}
		sender.setDefaultEncoding("UTF-8");

		Properties javaMailProps = sender.getJavaMailProperties();
		javaMailProps.put("mail.transport.protocol", "smtp");
		javaMailProps.put("mail.smtp.auth", String.valueOf(properties.isSmtpAuth()));
		javaMailProps.put("mail.smtp.starttls.enable", String.valueOf(properties.isSmtpStartTls()));
		javaMailProps.put("mail.smtp.starttls.required", String.valueOf(properties.isSmtpStartTls()));
		javaMailProps.put("mail.smtp.connectiontimeout", String.valueOf(Math.max(1000, properties.getConnectionTimeoutMs())));
		javaMailProps.put("mail.smtp.timeout", String.valueOf(Math.max(1000, properties.getTimeoutMs())));
		javaMailProps.put("mail.smtp.writetimeout", String.valueOf(Math.max(1000, properties.getTimeoutMs())));
		javaMailProps.put("mail.debug", "false");
		return sender;
	}
}
