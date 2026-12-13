package com.campus.placement.service;

import java.util.regex.Pattern;

import com.campus.placement.dto.AssistantAskRequest;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.exception.RagClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssistantService {

	private static final Logger LOGGER = LoggerFactory.getLogger(AssistantService.class);

	private static final Pattern CONVERSATION_ID_PATTERN = Pattern.compile("[0-9a-f]{32}");

	private final RagClientService ragClientService;

	private final ConversationOwnershipService ownershipService;

	public AssistantService(
			RagClientService ragClientService,
			ConversationOwnershipService ownershipService) {
		this.ragClientService = ragClientService;
		this.ownershipService = ownershipService;
	}

	public RagConversationDTO createConversation(Long authenticatedUserId) {
		requireAuthenticatedUser(authenticatedUserId);
		RagConversationDTO conversation;
		try {
			conversation = ragClientService.createConversation();
		} catch (RagClientException exception) {
			throw safeRagFailure(exception);
		}
		if (!isValidConversationId(conversation.conversationId())) {
			LOGGER.error("FastAPI returned a conversation with an invalid ID; cleanup was skipped.");
			throw new ResponseStatusException(
					HttpStatus.BAD_GATEWAY, "AI assistant service returned an invalid conversation.");
		}

		try {
			ownershipService.createOwnership(conversation.conversationId(), authenticatedUserId);
			return conversation;
		} catch (DataAccessException | TransactionException exception) {
			cleanupOrphanedConversation(conversation.conversationId());
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE, "Conversation ownership could not be saved.");
		}
	}

	public RagAskResponseDTO askQuestion(Long authenticatedUserId, AssistantAskRequest request) {
		requireAuthenticatedUser(authenticatedUserId);
		String conversationId = request.conversationId();
		if (conversationId != null) {
			validateConversationId(conversationId);
			requireOwnership(authenticatedUserId, conversationId);
		}

		try {
			return ragClientService.askQuestion(
					request.question(),
					request.companyId(),
					conversationId);
		} catch (RagClientException exception) {
			throw safeRagFailure(exception);
		}
	}

	public RagConversationHistoryDTO getConversationHistory(
			Long authenticatedUserId, String conversationId) {
		requireAuthenticatedUser(authenticatedUserId);
		validateConversationId(conversationId);
		requireOwnership(authenticatedUserId, conversationId);
		try {
			return ragClientService.getConversationHistory(conversationId);
		} catch (RagClientException exception) {
			throw safeRagFailure(exception);
		}
	}

	public void deleteConversation(Long authenticatedUserId, String conversationId) {
		requireAuthenticatedUser(authenticatedUserId);
		validateConversationId(conversationId);
		requireOwnership(authenticatedUserId, conversationId);
		try {
			ragClientService.deleteConversation(conversationId);
		} catch (RagClientException exception) {
			if (exception.getStatusCode().value() != HttpStatus.NOT_FOUND.value()) {
				throw safeRagFailure(exception);
			}
		}

		try {
			ownershipService.deleteOwnership(conversationId, authenticatedUserId);
		} catch (DataAccessException | TransactionException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Conversation was deleted remotely, but ownership cleanup failed.");
		}
	}

	private static void requireAuthenticatedUser(Long authenticatedUserId) {
		if (authenticatedUserId == null || authenticatedUserId <= 0) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required.");
		}
	}

	private static void validateConversationId(String conversationId) {
		if (!isValidConversationId(conversationId)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid conversation ID.");
		}
	}

	private void requireOwnership(Long authenticatedUserId, String conversationId) {
		try {
			if (!ownershipService.isOwnedBy(conversationId, authenticatedUserId)) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found.");
			}
		} catch (DataAccessException | TransactionException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE, "Conversation ownership could not be verified.");
		}
	}

	private void cleanupOrphanedConversation(String conversationId) {
		try {
			if (ownershipService.hasOwnership(conversationId)) {
				LOGGER.error(
						"Orphan cleanup skipped because conversation {} already has an ownership record.",
						conversationId);
				return;
			}
		} catch (DataAccessException | TransactionException exception) {
			LOGGER.error(
					"Orphan cleanup skipped because ownership could not be checked for conversation {}.",
					conversationId);
			return;
		}

		try {
			ragClientService.deleteConversation(conversationId);
		} catch (RagClientException exception) {
			if (exception.getStatusCode().value() != HttpStatus.NOT_FOUND.value()) {
				LOGGER.error("Failed to remove orphaned FastAPI conversation {}.", conversationId);
			}
		}
	}

	private static boolean isValidConversationId(String conversationId) {
		return conversationId != null && CONVERSATION_ID_PATTERN.matcher(conversationId).matches();
	}

	private static ResponseStatusException safeRagFailure(RagClientException exception) {
		HttpStatus status = switch (exception.getStatusCode().value()) {
			case 503 -> HttpStatus.SERVICE_UNAVAILABLE;
			case 504 -> HttpStatus.GATEWAY_TIMEOUT;
			case 404 -> HttpStatus.NOT_FOUND;
			default -> HttpStatus.BAD_GATEWAY;
		};
		String message = switch (status) {
			case SERVICE_UNAVAILABLE -> "AI assistant service is unavailable.";
			case GATEWAY_TIMEOUT -> "AI assistant service request timed out.";
			case NOT_FOUND -> "Conversation not found.";
			default -> "AI assistant request failed.";
		};
		return new ResponseStatusException(status, message);
	}
}
