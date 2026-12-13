package com.campus.placement.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.campus.placement.entity.OutboxEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

	@Query("""
			select event.id from OutboxEvent event
			where event.eventType in :eventTypes and (
				(event.status = :pending and event.nextAttemptAt <= :now)
				or (event.status = :processing and event.claimedAt <= :staleBefore)
				or (event.eventType = :deleteEventType and event.status = :blocked
					and event.lastError = :legacyDeletionError)
			)
			order by event.createdAt asc
			""")
	List<Long> findCandidateIds(
			@Param("eventTypes") List<OutboxEvent.EventType> eventTypes,
			@Param("pending") OutboxEvent.Status pending,
			@Param("processing") OutboxEvent.Status processing,
			@Param("blocked") OutboxEvent.Status blocked,
			@Param("deleteEventType") OutboxEvent.EventType deleteEventType,
			@Param("legacyDeletionError") String legacyDeletionError,
			@Param("now") LocalDateTime now,
			@Param("staleBefore") LocalDateTime staleBefore,
			Pageable pageable);

	boolean existsByDocumentIdAndEventTypeAndStatusIn(
			Long documentId, OutboxEvent.EventType eventType, List<OutboxEvent.Status> statuses);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select event from OutboxEvent event where event.id = :id")
	Optional<OutboxEvent> findByIdForUpdate(@Param("id") Long id);

	@Modifying(clearAutomatically = true)
	@Query("""
			update OutboxEvent event
			set event.status = :cancelled, event.lastError = :reason,
				event.updatedAt = :updatedAt
			where event.documentId = :documentId
				and event.eventType = :eventType
				and event.status = :pending
			""")
	int cancelPendingIndexEvents(
			@Param("documentId") Long documentId,
			@Param("eventType") OutboxEvent.EventType eventType,
			@Param("pending") OutboxEvent.Status pending,
			@Param("cancelled") OutboxEvent.Status cancelled,
			@Param("reason") String reason,
			@Param("updatedAt") LocalDateTime updatedAt);
}
