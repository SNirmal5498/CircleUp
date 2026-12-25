package com.circleup.report.service;

public class ReportAccessDeniedException extends RuntimeException {
	public ReportAccessDeniedException(String message) {
		super(message);
	}
}
