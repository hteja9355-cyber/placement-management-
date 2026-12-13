package com.campus.placement.dto;

import java.time.OffsetDateTime;

public record RagMessageDTO(
		String role,
		String content,
		OffsetDateTime timestamp) {
}
