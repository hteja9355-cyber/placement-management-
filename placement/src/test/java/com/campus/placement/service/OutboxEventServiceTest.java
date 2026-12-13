package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.campus.placement.config.OutboxProperties;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class OutboxEventServiceTest {

	@Mock
	private OutboxEventRepository outboxEventRepository;

	private OutboxProperties properties;

	private OutboxEventService outboxEventService;

	@BeforeEach
	void setUp() {
		properties = new OutboxProperties();
		outboxEventService = new OutboxEventService(outboxEventRepository, properties);
	}

	@Test
	void aClaimedEventCannotBeClaimedAgainUntilItsLeaseExpires() {
		OutboxEvent event = pendingIndexEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		Optional<OutboxEventTask> firstClaim = outboxEventService.claim(1L);
		Optional<OutboxEventTask> duplicateClaim = outboxEventService.claim(1L);

		assertTrue(firstClaim.isPresent());
		assertEquals(1, firstClaim.get().attemptCount());
		assertTrue(duplicateClaim.isEmpty());
		verify(outboxEventRepository).saveAndFlush(event);
	}

	@Test
	void retryableFailureUsesExponentialBackoffAndStaysPending() {
		OutboxEvent event = pendingIndexEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		outboxEventService.claim(1L);
		outboxEventService.markFailed(1L, "RAG indexing failed (HTTP 503).", true);

		assertEquals(OutboxEvent.Status.PENDING, event.getStatus());
		assertEquals("RAG indexing failed (HTTP 503).", event.getLastError());
		assertTrue(event.getNextAttemptAt().isAfter(LocalDateTime.now()));
		verify(outboxEventRepository, times(2)).saveAndFlush(event);
	}

	@Test
	void retryableDeletionFailureReturnsEventToPendingWithBackoff() {
		OutboxEvent event = pendingDeleteEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		outboxEventService.claim(1L);
		outboxEventService.markFailed(1L, "RAG document deletion failed (HTTP 503).", true);

		assertEquals(OutboxEvent.Status.PENDING, event.getStatus());
		assertEquals("RAG document deletion failed (HTTP 503).", event.getLastError());
		assertTrue(event.getNextAttemptAt().isAfter(LocalDateTime.now()));
	}

	@Test
	void reachingRetryLimitMakesTheEventTerminal() {
		properties.setMaximumAttempts(1);
		OutboxEvent event = pendingIndexEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		outboxEventService.claim(1L);
		outboxEventService.markFailed(1L, "RAG indexing failed (HTTP 503).", true);

		assertEquals(OutboxEvent.Status.FAILED, event.getStatus());
		assertNull(event.getNextAttemptAt());
	}

	@Test
	void deletionClaimWaitsForOutstandingIndexEvents() {
		OutboxEvent event = pendingDeleteEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));
		when(outboxEventRepository.existsByDocumentIdAndEventTypeAndStatusIn(
				42L,
				OutboxEvent.EventType.INDEX_DOCUMENT,
				List.of(OutboxEvent.Status.PENDING, OutboxEvent.Status.PROCESSING)))
				.thenReturn(true);

		assertTrue(outboxEventService.claim(1L).isEmpty());
		assertEquals(OutboxEvent.Status.PENDING, event.getStatus());
	}

	@Test
	void deletionEventCanBeClaimedAfterIndexingHasSettled() {
		OutboxEvent event = pendingDeleteEvent();
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		OutboxEventTask claim = outboxEventService.claim(1L).orElseThrow();

		assertEquals(OutboxEvent.EventType.DELETE_DOCUMENT, claim.eventType());
		assertEquals(OutboxEvent.Status.PROCESSING, event.getStatus());
	}

	@Test
	void previouslyBlockedUnsupportedDeletionEventsAreEligibleForProcessing() {
		OutboxEvent event = pendingDeleteEvent();
		event.setStatus(OutboxEvent.Status.BLOCKED);
		event.setLastError("FastAPI document deletion by source document ID is not supported.");
		when(outboxEventRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

		OutboxEventTask claim = outboxEventService.claim(1L).orElseThrow();

		assertEquals(OutboxEvent.EventType.DELETE_DOCUMENT, claim.eventType());
		assertEquals(OutboxEvent.Status.PROCESSING, event.getStatus());
	}

	@Test
	void candidateQueryIncludesIndexAndDeletionEvents() {
		outboxEventService.findCandidateIds();

		verify(outboxEventRepository).findCandidateIds(
				argThat((List<OutboxEvent.EventType> eventTypes) -> eventTypes.containsAll(List.of(
						OutboxEvent.EventType.INDEX_DOCUMENT, OutboxEvent.EventType.DELETE_DOCUMENT))),
				eq(OutboxEvent.Status.PENDING),
				eq(OutboxEvent.Status.PROCESSING),
				eq(OutboxEvent.Status.BLOCKED),
				eq(OutboxEvent.EventType.DELETE_DOCUMENT),
				eq("FastAPI document deletion by source document ID is not supported."),
				any(LocalDateTime.class),
				any(LocalDateTime.class),
				any(Pageable.class));
	}

	private static OutboxEvent pendingIndexEvent() {
		LocalDateTime now = LocalDateTime.now();
		OutboxEvent event = new OutboxEvent();
		event.setId(1L);
		event.setEventType(OutboxEvent.EventType.INDEX_DOCUMENT);
		event.setStatus(OutboxEvent.Status.PENDING);
		event.setDocumentId(42L);
		event.setCompanyId("101");
		event.setAttemptCount(0);
		event.setNextAttemptAt(now.minusSeconds(1));
		event.setCreatedAt(now.minusSeconds(1));
		event.setUpdatedAt(now.minusSeconds(1));
		return event;
	}

	private static OutboxEvent pendingDeleteEvent() {
		OutboxEvent event = pendingIndexEvent();
		event.setEventType(OutboxEvent.EventType.DELETE_DOCUMENT);
		return event;
	}
}
