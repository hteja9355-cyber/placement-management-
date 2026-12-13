package com.campus.placement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AssistantAskRequest(
		@NotBlank
		@Size(max = 4000)
		String question,
		@NotBlank
		@Size(max = 128)
		String companyId,
		@Pattern(regexp = "[0-9a-f]{32}", message = "conversationId must be a valid conversation ID.")
		String conversationId) {
}
