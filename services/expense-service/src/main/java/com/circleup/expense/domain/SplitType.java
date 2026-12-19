package com.circleup.expense.domain;

/**
 * Supported strategies for splitting a group expense across members.
 */
public enum SplitType {
	EQUAL,
	FIXED,
	PERCENTAGE,
	CUSTOM
}
