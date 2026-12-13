package com.campus.placement.service;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Objects;

import com.campus.placement.config.RagClientProperties;
import com.campus.placement.dto.RagAskRequestDTO;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.dto.RagIndexResponseDTO;
import com.campus.placement.exception.RagClientException;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Service
public class RagClientService {

	private final RestClient restClient;

	private final RagClientProperties properties;

	public RagClientService(RestClient ragRestClient, RagClientProperties properties) {
		this.restClient = ragRestClient;
		this.properties = properties;
	}

	public RagIndexResponseDTO indexDocument(String companyId, String fileName, byte[] pdfBytes) {
		return indexDocument(companyId, null, fileName, pdfBytes);
	}

	public RagIndexResponseDTO indexDocument(
			String companyId, String sourceDocumentId, String fileName, byte[] pdfBytes) {
		Objects.requireNonNull(companyId, "companyId must not be null.");
		if (sourceDocumentId != null
				&& (sourceDocumentId.isBlank() || sourceDocumentId.length() > 128)) {
			throw new IllegalArgumentException("sourceDocumentId must be a non-empty ID of at most 128 characters.");
		}
		if (fileName == null || fileName.isBlank()) {
			throw new IllegalArgumentException("fileName must not be blank.");
		}
		Objects.requireNonNull(pdfBytes, "pdfBytes must not be null.");

		ByteArrayResource pdfResource = new ByteArrayResource(pdfBytes) {
			@Override
			public String getFilename() {
				return fileName;
			}
		};
		HttpHeaders fileHeaders = new HttpHeaders();
		fileHeaders.setContentType(MediaType.APPLICATION_PDF);
		fileHeaders.setContentDispositionFormData("file", fileName);

		MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
		parts.add("company_id", companyId);
		if (sourceDocumentId != null) {
			parts.add("source_document_id", sourceDocumentId);
		}
		parts.add("file", new HttpEntity<>(pdfResource, fileHeaders));

		return execute(() -> requireBody(restClient.post()
				.uri("/documents/index")
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(parts)
				.retrieve()
				.body(RagIndexResponseDTO.class)));
	}

	public void deleteIndexedDocument(Long sourceDocumentId) {
		if (sourceDocumentId == null || sourceDocumentId <= 0) {
			throw new IllegalArgumentException("sourceDocumentId must be a positive ID.");
		}
		execute(() -> {
			restClient.delete()
					.uri("/documents/{sourceDocumentId}/index", sourceDocumentId.toString())
					.retrieve()
					.toBodilessEntity();
			return null;
		});
	}

	public RagAskResponseDTO askQuestion(String question, String companyId, String conversationId) {
		RagAskRequestDTO request = new RagAskRequestDTO(question, companyId, conversationId);
		return execute(() -> requireBody(restClient.post()
				.uri("/ask")
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(RagAskResponseDTO.class)));
	}

	public RagConversationDTO createConversation() {
		return execute(() -> requireBody(restClient.post()
				.uri("/conversations")
				.retrieve()
				.body(RagConversationDTO.class)));
	}

	public RagConversationHistoryDTO getConversationHistory(String conversationId) {
		return execute(() -> requireBody(restClient.get()
				.uri("/conversations/{conversationId}/history", conversationId)
				.retrieve()
				.body(RagConversationHistoryDTO.class)));
	}

	public void deleteConversation(String conversationId) {
		execute(() -> {
			restClient.delete()
					.uri("/conversations/{conversationId}", conversationId)
					.retrieve()
					.toBodilessEntity();
			return null;
		});
	}

	private <T> T execute(RestCall<T> call) {
		if (properties.getInternalApiKey().isBlank()) {
			throw new RagClientException(
					"RAG service authentication is not configured.",
					HttpStatus.SERVICE_UNAVAILABLE);
		}
		try {
			return call.execute();
		} catch (RestClientResponseException exception) {
			HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
			throw new RagClientException(
					"RAG service returned an unsuccessful response (HTTP "
							+ exception.getStatusCode().value() + ").",
					status == null ? exception.getStatusCode() : status);
		} catch (ResourceAccessException exception) {
			if (hasTimeoutCause(exception)) {
				throw new RagClientException("RAG service request timed out.", HttpStatus.GATEWAY_TIMEOUT);
			}
			throw new RagClientException("RAG service is unavailable.", HttpStatus.SERVICE_UNAVAILABLE);
		} catch (RestClientException exception) {
			throw new RagClientException("RAG service request failed.", HttpStatus.BAD_GATEWAY);
		}
	}

	private static <T> T requireBody(T body) {
		if (body == null) {
			throw new RagClientException(
					"RAG service returned an empty response.",
					HttpStatus.BAD_GATEWAY);
		}
		return body;
	}

	private static boolean hasTimeoutCause(Throwable throwable) {
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof SocketTimeoutException || current instanceof HttpTimeoutException) {
				return true;
			}
			if (current instanceof IOException && current.getClass().getSimpleName().contains("Timeout")) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	@FunctionalInterface
	private interface RestCall<T> {
		T execute();
	}
}
