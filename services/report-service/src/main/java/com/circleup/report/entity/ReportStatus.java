package com.circleup.report.entity;

public enum ReportStatus {
	PENDING,
	UNDER_REVIEW,
	RESOLVED,
	REJECTED;

	public boolean isTerminal() {
		return this == RESOLVED || this == REJECTED;
	}
}
