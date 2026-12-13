package com.campus.placement.dto;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RagConversationHistoryDTO(
		@JsonProperty("conversation_id") String conversationId,
		@JsonProperty("created_at") OffsetDateTime createdAt,
		@JsonProperty("updated_at") OffsetDateTime updatedAt,
		List<RagMessageDTO> messages) {
}
