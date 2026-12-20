package com.circleup.expense.service;

import com.circleup.expense.domain.GroupBalanceLock;
import com.circleup.expense.repository.GroupBalanceLockRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Ensures the per-group lock row exists before acquiring a pessimistic database write lock.
 */
@Component
class SettlementLockHelper {

	private final GroupBalanceLockRepository lockRepository;

	SettlementLockHelper(GroupBalanceLockRepository lockRepository) {
		this.lockRepository = lockRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void ensureLockRowExists(UUID groupId) {
		if (lockRepository.existsById(groupId)) {
			return;
		}
		try {
			lockRepository.saveAndFlush(new GroupBalanceLock(groupId));
		} catch (DataIntegrityViolationException ignored) {
			// Another concurrent caller inserted the lock row first.
		}
	}
}
