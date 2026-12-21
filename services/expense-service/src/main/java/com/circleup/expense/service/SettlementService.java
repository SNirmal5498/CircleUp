package com.circleup.expense.service;

import com.circleup.expense.domain.Settlement;
import com.circleup.expense.repository.SettlementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Coordinates settlement recording with per-group concurrency locking and historical retrieval.
 */
@Service
public class SettlementService {

	private final SettlementLockHelper lockHelper;
	private final SettlementTransactionService transactionService;
	private final SettlementRepository settlementRepository;
	private final ExpenseAccessPolicy accessPolicy;
	private final ConcurrentHashMap<UUID, ReentrantLock> groupLocks = new ConcurrentHashMap<>();

	public SettlementService(
			SettlementLockHelper lockHelper,
			SettlementTransactionService transactionService,
			SettlementRepository settlementRepository,
			ExpenseAccessPolicy accessPolicy) {
		this.lockHelper = lockHelper;
		this.transactionService = transactionService;
		this.settlementRepository = settlementRepository;
		this.accessPolicy = accessPolicy;
	}

	/**
	 * Records a partial or full settlement after serializing concurrent operations on the target group.
	 */
	public Settlement recordSettlement(RecordSettlementCommand command) {
		Objects.requireNonNull(command, "Settlement command must not be null");
		UUID groupId = Objects.requireNonNull(command.groupId(), "Group ID must not be null");
		UUID fromUserId = Objects.requireNonNull(command.fromUserId(), "From user ID must not be null");
		UUID toUserId = Objects.requireNonNull(command.toUserId(), "To user ID must not be null");
		SplitValidationSupport.requirePositiveTotal(command.amount());
		if (fromUserId.equals(toUserId)) {
			throw new IllegalArgumentException("Payer and recipient must be different users");
		}

		accessPolicy.assertCanRecordSettlement(command.recordedByUserId(), groupId, fromUserId, toUserId);

		ReentrantLock groupLock = groupLocks.computeIfAbsent(groupId, ignored -> new ReentrantLock());
		groupLock.lock();
		try {
			lockHelper.ensureLockRowExists(groupId);
			return transactionService.recordInTransaction(command);
		} finally {
			groupLock.unlock();
		}
	}

	@Transactional(readOnly = true)
	public Settlement getSettlement(UUID settlementId) {
		Objects.requireNonNull(settlementId, "Settlement ID must not be null");
		return settlementRepository.findById(settlementId)
				.orElseThrow(() -> new SettlementNotFoundException(settlementId));
	}

	@Transactional(readOnly = true)
	public List<Settlement> getSettlementsForGroup(UUID groupId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		return settlementRepository.findByGroupIdOrderBySettledAtDescCreatedAtDesc(groupId);
	}

	@Transactional(readOnly = true)
	public List<Settlement> getSettlementsForGroupParticipant(UUID groupId, UUID userId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(userId, "User ID must not be null");
		return settlementRepository.findByGroupIdAndParticipantOrderBySettledAtDescCreatedAtDesc(groupId, userId);
	}
}
