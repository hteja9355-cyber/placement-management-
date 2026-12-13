package com.campus.placement.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RagAskResponseDTO(
		String answer,
		@JsonProperty("conversation_id") String conversationId) {
}
