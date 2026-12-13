package com.campus.placement.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.campus.placement.config.OutboxProperties;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.repository.OutboxEventRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxEventService {

	private static final String LEGACY_DELETION_UNSUPPORTED =
			"FastAPI document deletion by source document ID is not supported.";

	private final OutboxEventRepository outboxEventRepository;

	private final OutboxProperties properties;

	public OutboxEventService(OutboxEventRepository outboxEventRepository, OutboxProperties properties) {
		this.outboxEventRepository = outboxEventRepository;
		this.properties = properties;
	}

	@Transactional(readOnly = true)
	public List<Long> findCandidateIds() {
		LocalDateTime now = LocalDateTime.now();
		return outboxEventRepository.findCandidateIds(
				List.of(OutboxEvent.EventType.INDEX_DOCUMENT, OutboxEvent.EventType.DELETE_DOCUMENT),
				OutboxEvent.Status.PENDING,
				OutboxEvent.Status.PROCESSING,
				OutboxEvent.Status.BLOCKED,
				OutboxEvent.EventType.DELETE_DOCUMENT,
				LEGACY_DELETION_UNSUPPORTED,
				now,
				now.minus(properties.getProcessingTimeout()),
				PageRequest.of(0, properties.getBatchSize()));
	}

	@Transactional
	public Optional<OutboxEventTask> claim(Long eventId) {
		LocalDateTime now = LocalDateTime.now();
		Optional<OutboxEvent> found = outboxEventRepository.findByIdForUpdate(eventId);
		if (found.isEmpty()) {
			return Optional.empty();
		}

		OutboxEvent event = found.get();
		boolean duePending = event.getStatus() == OutboxEvent.Status.PENDING
				&& !event.getNextAttemptAt().isAfter(now);
		boolean staleClaim = event.getStatus() == OutboxEvent.Status.PROCESSING
				&& event.getClaimedAt() != null
				&& !event.getClaimedAt().isAfter(now.minus(properties.getProcessingTimeout()));
		boolean legacyBlockedDeletion = event.getEventType() == OutboxEvent.EventType.DELETE_DOCUMENT
				&& event.getStatus() == OutboxEvent.Status.BLOCKED
				&& LEGACY_DELETION_UNSUPPORTED.equals(event.getLastError());
		if (!duePending && !staleClaim && !legacyBlockedDeletion) {
			return Optional.empty();
		}
		if (event.getEventType() == OutboxEvent.EventType.DELETE_DOCUMENT
				&& outboxEventRepository.existsByDocumentIdAndEventTypeAndStatusIn(
						event.getDocumentId(),
						OutboxEvent.EventType.INDEX_DOCUMENT,
						List.of(OutboxEvent.Status.PENDING, OutboxEvent.Status.PROCESSING))) {
			return Optional.empty();
		}
		if (event.getAttemptCount() >= properties.getMaximumAttempts()) {
			event.setStatus(OutboxEvent.Status.FAILED);
			event.setLastError("Maximum document " + event.getEventType().name().toLowerCase()
					+ " attempts reached.");
			event.setClaimedAt(null);
			event.setUpdatedAt(now);
			outboxEventRepository.saveAndFlush(event);
			return Optional.empty();
		}

		event.setStatus(OutboxEvent.Status.PROCESSING);
		event.setAttemptCount(event.getAttemptCount() + 1);
		event.setClaimedAt(now);
		event.setUpdatedAt(now);
		outboxEventRepository.saveAndFlush(event);
		return Optional.of(new OutboxEventTask(
				event.getId(),
				event.getDocumentId(),
				event.getCompanyId(),
				event.getAttemptCount(),
				event.getEventType()));
	}

	@Transactional
	public void markCompleted(Long eventId) {
		OutboxEvent event = findProcessingEvent(eventId);
		LocalDateTime now = LocalDateTime.now();
		event.setStatus(OutboxEvent.Status.COMPLETED);
		event.setCompletedAt(now);
		event.setClaimedAt(null);
		event.setLastError(null);
		event.setUpdatedAt(now);
		outboxEventRepository.saveAndFlush(event);
	}

	@Transactional
	public void markCancelled(Long eventId, String reason) {
		OutboxEvent event = findProcessingEvent(eventId);
		event.setStatus(OutboxEvent.Status.CANCELLED);
		event.setClaimedAt(null);
		event.setLastError(reason);
		event.setUpdatedAt(LocalDateTime.now());
		outboxEventRepository.saveAndFlush(event);
	}

	@Transactional
	public void markFailed(Long eventId, String safeError, boolean retryable) {
		OutboxEvent event = findProcessingEvent(eventId);
		LocalDateTime now = LocalDateTime.now();
		boolean retry = retryable && event.getAttemptCount() < properties.getMaximumAttempts();
		event.setStatus(retry ? OutboxEvent.Status.PENDING : OutboxEvent.Status.FAILED);
		event.setClaimedAt(null);
		event.setLastError(safeError);
		event.setNextAttemptAt(retry ? now.plus(backoffForAttempt(event.getAttemptCount())) : null);
		event.setUpdatedAt(now);
		outboxEventRepository.saveAndFlush(event);
	}

	private OutboxEvent findProcessingEvent(Long eventId) {
		OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId)
				.orElseThrow(() -> new IllegalStateException("Outbox event no longer exists."));
		if (event.getStatus() != OutboxEvent.Status.PROCESSING) {
			throw new IllegalStateException("Outbox event is not being processed.");
		}
		return event;
	}

	private java.time.Duration backoffForAttempt(int attemptCount) {
		long initialMillis = Math.max(1L, properties.getInitialBackoff().toMillis());
		long maximumMillis = Math.max(initialMillis, properties.getMaximumBackoff().toMillis());
		int exponent = Math.max(0, Math.min(attemptCount - 1, 30));
		long multiplier = 1L << exponent;
		long delayMillis = initialMillis > maximumMillis / multiplier
				? maximumMillis
				: Math.min(initialMillis * multiplier, maximumMillis);
		return java.time.Duration.ofMillis(delayMillis);
	}
}
