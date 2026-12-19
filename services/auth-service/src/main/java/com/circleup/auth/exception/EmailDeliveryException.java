package com.circleup.auth.exception;

/**
 * Thrown when verification email delivery fails or no email provider is configured in production.
 */
public class EmailDeliveryException extends RuntimeException {

	public static final String ERROR_CODE = "EMAIL_DELIVERY_UNAVAILABLE";

	public EmailDeliveryException(String message) {
		super(message);
	}

	public EmailDeliveryException(String message, Throwable cause) {
		super(message, cause);
	}
}
