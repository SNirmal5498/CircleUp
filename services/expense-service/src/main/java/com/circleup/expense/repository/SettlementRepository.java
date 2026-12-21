package com.circleup.expense.repository;

import com.circleup.expense.domain.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Settlement} records.
 */
public interface SettlementRepository extends JpaRepository<Settlement, UUID> {

	List<Settlement> findByGroupIdOrderBySettledAtDescCreatedAtDesc(UUID groupId);

	@Query("""
			select s from Settlement s
			where s.groupId = :groupId
			  and (s.fromUserId = :userId or s.toUserId = :userId)
			order by s.settledAt desc, s.createdAt desc
			""")
	List<Settlement> findByGroupIdAndParticipantOrderBySettledAtDescCreatedAtDesc(
			@Param("groupId") UUID groupId,
			@Param("userId") UUID userId);

	Optional<Settlement> findByIdAndGroupId(UUID id, UUID groupId);

	boolean existsByGroupIdAndIdempotencyKey(UUID groupId, String idempotencyKey);
}
