package com.campus.placement.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RagAskRequestDTO(
		String question,
		@JsonProperty("company_id") String companyId,
		@JsonProperty("conversation_id") String conversationId) {
}
