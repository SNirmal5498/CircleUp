package com.circleup.expense.repository;

import com.circleup.expense.domain.GroupBalanceLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for acquiring per-group pessimistic write locks during settlements.
 */
public interface GroupBalanceLockRepository extends JpaRepository<GroupBalanceLock, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select l from GroupBalanceLock l where l.groupId = :groupId")
	Optional<GroupBalanceLock> findForUpdateByGroupId(@Param("groupId") UUID groupId);
}
