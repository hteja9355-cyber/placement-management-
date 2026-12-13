package com.campus.placement.dto;

import java.time.LocalDateTime;

public record CompanyDocumentResponseDTO(
		Long id,
		Long companyId,
		String originalFileName,
		String storedFileName,
		String filePath,
		String contentType,
		Long fileSize,
		LocalDateTime uploadedAt) {
}
