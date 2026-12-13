package com.campus.placement.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RagIndexResponseDTO(
		@JsonProperty("company_id") String companyId,
		@JsonProperty("chunk_count") int chunkCount) {
}
