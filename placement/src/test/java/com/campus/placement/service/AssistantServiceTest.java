package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;

import com.campus.placement.dto.AssistantAskRequest;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.exception.RagClientException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

	private static final Long STUDENT_ID = 42L;

	private static final String CONVERSATION_ID = "0123456789abcdef0123456789abcdef";

	@Mock
	private RagClientService ragClientService;

	@Mock
	private ConversationOwnershipService ownershipService;

	@InjectMocks
	private AssistantService assistantService;

	@Test
	void standaloneQuestionDelegatesWithoutConversationHistory() {
		AssistantAskRequest request = new AssistantAskRequest(
				"What is the package?", "company-101", null);
		RagAskResponseDTO response = new RagAskResponseDTO("The documents do not specify this.", null);
		when(ragClientService.askQuestion(request.question(), request.companyId(), null))
				.thenReturn(response);

		assertEquals(response, assistantService.askQuestion(42L, request));

		verify(ragClientService).askQuestion(request.question(), request.companyId(), null);
	}

	@Test
	void conversationCreationPersistsOwnershipForAuthenticatedUser() {
		RagConversationDTO conversation = conversation();
		when(ragClientService.createConversation()).thenReturn(conversation);

		assertEquals(conversation, assistantService.createConversation(STUDENT_ID));

		verify(ownershipService).createOwnership(CONVERSATION_ID, STUDENT_ID);
	}

	@Test
	void ownerCanReadHistory() {
		RagConversationHistoryDTO history = new RagConversationHistoryDTO(
				CONVERSATION_ID, OffsetDateTime.now(), OffsetDateTime.now(), List.of());
		when(ownershipService.isOwnedBy(CONVERSATION_ID, STUDENT_ID)).thenReturn(true);
		when(ragClientService.getConversationHistory(CONVERSATION_ID)).thenReturn(history);

		assertEquals(history, assistantService.getConversationHistory(STUDENT_ID, CONVERSATION_ID));

		var ordered = inOrder(ownershipService, ragClientService);
		ordered.verify(ownershipService).isOwnedBy(CONVERSATION_ID, STUDENT_ID);
		ordered.verify(ragClientService).getConversationHistory(CONVERSATION_ID);
	}

	@Test
	void onlyOwnerCanReadDeleteOrAskWithConversation() {
		when(ownershipService.isOwnedBy(CONVERSATION_ID, 99L)).thenReturn(false);
		AssistantAskRequest followUp = new AssistantAskRequest(
				"What about its package?", "company-101", CONVERSATION_ID);

		assertNotFound(() -> assistantService.getConversationHistory(99L, CONVERSATION_ID));
		assertNotFound(() -> assistantService.deleteConversation(99L, CONVERSATION_ID));
		assertNotFound(() -> assistantService.askQuestion(99L, followUp));

		verifyNoInteractions(ragClientService);
	}

	@Test
	void followUpOwnershipIsVerifiedBeforeQuestionIsForwarded() {
		AssistantAskRequest followUp = new AssistantAskRequest(
				"What about its package?", "company-101", CONVERSATION_ID);
		when(ownershipService.isOwnedBy(CONVERSATION_ID, STUDENT_ID)).thenReturn(true);
		RagAskResponseDTO response = new RagAskResponseDTO("See the company documents.", CONVERSATION_ID);
		when(ragClientService.askQuestion(followUp.question(), followUp.companyId(), CONVERSATION_ID))
				.thenReturn(response);

		assertEquals(response, assistantService.askQuestion(STUDENT_ID, followUp));

		var ordered = inOrder(ownershipService, ragClientService);
		ordered.verify(ownershipService).isOwnedBy(CONVERSATION_ID, STUDENT_ID);
		ordered.verify(ragClientService).askQuestion(
				followUp.question(), followUp.companyId(), CONVERSATION_ID);
	}

	@Test
	void failedOwnershipSaveCompensatesByDeletingTheOrphanedRemoteConversation() {
		when(ragClientService.createConversation()).thenReturn(conversation());
		doThrow(new DataAccessResourceFailureException("database unavailable"))
				.when(ownershipService).createOwnership(CONVERSATION_ID, STUDENT_ID);
		when(ownershipService.hasOwnership(CONVERSATION_ID)).thenReturn(false);

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.createConversation(STUDENT_ID));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		verify(ragClientService).deleteConversation(CONVERSATION_ID);
	}

	@Test
	void duplicateConversationIdIsNotDeletedDuringOwnershipFailureCompensation() {
		when(ragClientService.createConversation()).thenReturn(conversation());
		doThrow(new DataAccessResourceFailureException("database unavailable"))
				.when(ownershipService).createOwnership(CONVERSATION_ID, STUDENT_ID);
		when(ownershipService.hasOwnership(CONVERSATION_ID)).thenReturn(true);

		assertThrows(ResponseStatusException.class, () -> assistantService.createConversation(STUDENT_ID));

		verify(ragClientService, never()).deleteConversation(CONVERSATION_ID);
	}

	@Test
	void failedFastApiCreateDoesNotAttemptToPersistOwnership() {
		when(ragClientService.createConversation())
				.thenThrow(new RagClientException("private upstream error", HttpStatus.SERVICE_UNAVAILABLE));

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.createConversation(STUDENT_ID));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		verifyNoInteractions(ownershipService);
	}

	@Test
	void failedFastApiDeleteRetainsOwnershipRecord() {
		when(ownershipService.isOwnedBy(CONVERSATION_ID, STUDENT_ID)).thenReturn(true);
		doThrow(new RagClientException("private upstream error", HttpStatus.SERVICE_UNAVAILABLE))
				.when(ragClientService).deleteConversation(CONVERSATION_ID);

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.deleteConversation(STUDENT_ID, CONVERSATION_ID));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		verify(ownershipService, never()).deleteOwnership(CONVERSATION_ID, STUDENT_ID);
	}

	@Test
	void ownershipDatabaseFailureIsSafeAndDoesNotCallFastApi() {
		when(ownershipService.isOwnedBy(CONVERSATION_ID, STUDENT_ID))
				.thenThrow(new DataAccessResourceFailureException("database unavailable"));

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.getConversationHistory(STUDENT_ID, CONVERSATION_ID));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		assertEquals("Conversation ownership could not be verified.", exception.getReason());
		verifyNoInteractions(ragClientService);
	}

	@Test
	void ownershipCleanupFailureAfterRemoteDeleteReturnsServiceUnavailable() {
		when(ownershipService.isOwnedBy(CONVERSATION_ID, STUDENT_ID)).thenReturn(true);
		doThrow(new DataAccessResourceFailureException("database unavailable"))
				.when(ownershipService).deleteOwnership(CONVERSATION_ID, STUDENT_ID);

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.deleteConversation(STUDENT_ID, CONVERSATION_ID));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		var ordered = inOrder(ragClientService, ownershipService);
		ordered.verify(ragClientService).deleteConversation(CONVERSATION_ID);
		ordered.verify(ownershipService).deleteOwnership(CONVERSATION_ID, STUDENT_ID);
	}

	@Test
	void invalidConversationIdIsRejected() {
		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.getConversationHistory(42L, "not-valid"));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verifyNoInteractions(ragClientService);
	}

	@Test
	void downstreamErrorsAreMappedToSafePublicMessages() {
		AssistantAskRequest request = new AssistantAskRequest("Question?", "company-101", null);
		when(ragClientService.askQuestion(request.question(), request.companyId(), null))
				.thenThrow(new RagClientException("private upstream detail", HttpStatus.GATEWAY_TIMEOUT));

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> assistantService.askQuestion(42L, request));

		assertEquals(HttpStatus.GATEWAY_TIMEOUT, exception.getStatusCode());
		assertEquals("AI assistant service request timed out.", exception.getReason());
	}

	private static RagConversationDTO conversation() {
		OffsetDateTime now = OffsetDateTime.now();
		return new RagConversationDTO(CONVERSATION_ID, now, now);
	}

	private static void assertNotFound(Runnable operation) {
		ResponseStatusException exception = assertThrows(ResponseStatusException.class, operation::run);
		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
	}
}
