package com.campus.placement.controller;

import jakarta.validation.Valid;
import com.campus.placement.dto.AssistantAskRequest;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.service.AssistantService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

	private final AssistantService assistantService;

	public AssistantController(AssistantService assistantService) {
		this.assistantService = assistantService;
	}

	@PostMapping("/conversations")
	public ResponseEntity<RagConversationDTO> createConversation(
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		RagConversationDTO conversation = assistantService.createConversation(principal.getUserId());
		return ResponseEntity.status(HttpStatus.CREATED).body(conversation);
	}

	@PostMapping("/ask")
	public ResponseEntity<RagAskResponseDTO> askQuestion(
			@Valid @RequestBody AssistantAskRequest request,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		return ResponseEntity.ok(assistantService.askQuestion(principal.getUserId(), request));
	}

	@GetMapping("/conversations/{conversationId}/history")
	public ResponseEntity<RagConversationHistoryDTO> getConversationHistory(
			@PathVariable String conversationId,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		return ResponseEntity.ok(
				assistantService.getConversationHistory(principal.getUserId(), conversationId));
	}

	@DeleteMapping("/conversations/{conversationId}")
	public ResponseEntity<Void> deleteConversation(
			@PathVariable String conversationId,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		assistantService.deleteConversation(principal.getUserId(), conversationId);
		return ResponseEntity.noContent().build();
	}
}
