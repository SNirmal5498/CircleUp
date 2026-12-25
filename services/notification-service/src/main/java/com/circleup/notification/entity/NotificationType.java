package com.circleup.notification.entity;

public enum NotificationType {
	GROUP_INVITATION(Category.GROUP),
	GROUP_MEMBER_ADDED(Category.GROUP),
	GROUP_MEMBER_REMOVED(Category.GROUP),
	GROUP_ROLE_CHANGED(Category.GROUP),
	EXPENSE_CREATED(Category.EXPENSE),
	EXPENSE_UPDATED(Category.EXPENSE),
	SETTLEMENT_RECORDED(Category.EXPENSE),
	CALL_STARTED(Category.CALL),
	CALL_MISSED(Category.CALL),
	REPORT_SUBMITTED(Category.REPORT),
	REPORT_DECISION(Category.REPORT);

	public enum Category {
		GROUP,
		EXPENSE,
		CALL,
		REPORT
	}

	private final Category category;

	NotificationType(Category category) {
		this.category = category;
	}

	public Category getCategory() {
		return category;
	}
}
