package com.campus.placement.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

import com.campus.placement.entity.CompanyDocument;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.exception.RagClientException;
import com.campus.placement.repository.CompanyDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.unit.DataSize;

@Component
@ConditionalOnProperty(prefix = "app.outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DocumentIndexOutboxWorker {

	private static final Logger LOGGER = LoggerFactory.getLogger(DocumentIndexOutboxWorker.class);

	private static final String STORED_FILE_NAME_PATTERN =
			"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.pdf";

	private final OutboxEventService outboxEventService;

	private final CompanyDocumentRepository companyDocumentRepository;

	private final RagClientService ragClientService;

	private final long maximumUploadSize;

	public DocumentIndexOutboxWorker(
			OutboxEventService outboxEventService,
			CompanyDocumentRepository companyDocumentRepository,
			RagClientService ragClientService,
			@Value("${app.company-documents.max-file-size:10MB}") DataSize maximumUploadSize) {
		this.outboxEventService = outboxEventService;
		this.companyDocumentRepository = companyDocumentRepository;
		this.ragClientService = ragClientService;
		this.maximumUploadSize = maximumUploadSize.toBytes();
	}

	@Scheduled(fixedDelayString = "${app.outbox.poll-interval:PT5S}")
	public void pollPendingEvents() {
		for (Long eventId : outboxEventService.findCandidateIds()) {
			try {
				processEvent(eventId);
			} catch (RuntimeException exception) {
				LOGGER.error(
						"Document outbox event {} could not be updated; a stale claim will be recovered.",
						eventId);
			}
		}
	}

	public void processEvent(Long eventId) {
		Optional<OutboxEventTask> claimed = outboxEventService.claim(eventId);
		if (claimed.isEmpty()) {
			return;
		}

		OutboxEventTask event = claimed.get();
		if (event.eventType() == OutboxEvent.EventType.DELETE_DOCUMENT) {
			processDeletionEvent(event);
			return;
		}

		Optional<CompanyDocument> document = companyDocumentRepository.findById(event.documentId());
		if (document.isEmpty()) {
			outboxEventService.markCancelled(event.eventId(), "The company document was deleted before indexing.");
			return;
		}

		Path pdfPath;
		try {
			pdfPath = validatedPdfPath(document.get());
		} catch (IllegalArgumentException exception) {
			failPermanently(event, "The stored PDF path is invalid.");
			return;
		}

		try {
			if (Files.notExists(pdfPath)) {
				if (!companyDocumentRepository.existsById(event.documentId())) {
					outboxEventService.markCancelled(
							event.eventId(), "The company document was deleted before indexing.");
				} else {
					failPermanently(event, "The stored PDF file is missing.");
				}
				return;
			}
			long fileSize = Files.size(pdfPath);
			if (fileSize <= 0 || fileSize > maximumUploadSize
					|| fileSize != document.get().getFileSize()) {
				failPermanently(event, "The stored PDF file has an invalid size.");
				return;
			}
			byte[] pdfBytes = Files.readAllBytes(pdfPath);
			ragClientService.indexDocument(
					event.companyId(),
					Long.toString(event.documentId()),
					document.get().getStoredFileName(),
					pdfBytes);
			outboxEventService.markCompleted(event.eventId());
		} catch (NoSuchFileException exception) {
			if (!companyDocumentRepository.existsById(event.documentId())) {
				outboxEventService.markCancelled(
						event.eventId(), "The company document was deleted before indexing.");
			} else {
				failPermanently(event, "The stored PDF file is missing.");
			}
		} catch (RagClientException exception) {
			int status = exception.getStatusCode().value();
			boolean retryable = status == 408 || status == 429 || status >= 500;
			String safeError = "RAG indexing failed (HTTP " + status + ").";
			LOGGER.warn("Document indexing event {} failed with HTTP {}.", event.eventId(), status);
			outboxEventService.markFailed(event.eventId(), safeError, retryable);
		} catch (IOException exception) {
			LOGGER.warn("Document indexing event {} could not read its PDF.", event.eventId());
			outboxEventService.markFailed(event.eventId(), "The stored PDF file could not be read.", true);
		} catch (RuntimeException exception) {
			LOGGER.warn("Document indexing event {} failed unexpectedly.", event.eventId());
			outboxEventService.markFailed(event.eventId(), "Unexpected document indexing failure.", true);
		}
	}

	private void processDeletionEvent(OutboxEventTask event) {
		try {
			ragClientService.deleteIndexedDocument(event.documentId());
			outboxEventService.markCompleted(event.eventId());
		} catch (RagClientException exception) {
			int status = exception.getStatusCode().value();
			boolean retryable = status == 408 || status == 429 || status >= 500;
			LOGGER.warn("Document deletion event {} failed with HTTP {}.", event.eventId(), status);
			outboxEventService.markFailed(
					event.eventId(),
					"RAG document deletion failed (HTTP " + status + ").",
					retryable);
		} catch (RuntimeException exception) {
			LOGGER.warn("Document deletion event {} failed unexpectedly.", event.eventId());
			outboxEventService.markFailed(
					event.eventId(), "Unexpected document deletion failure.", true);
		}
	}

	private static Path validatedPdfPath(CompanyDocument document) {
		String storedFileName = document.getStoredFileName();
		if (storedFileName == null || !storedFileName.matches(STORED_FILE_NAME_PATTERN)
				|| document.getFilePath() == null) {
			throw new IllegalArgumentException("Invalid stored PDF path.");
		}
		Path path = Path.of(document.getFilePath()).toAbsolutePath().normalize();
		if (path.getParent() == null || !storedFileName.equals(path.getFileName().toString())) {
			throw new IllegalArgumentException("Invalid stored PDF path.");
		}
		return path;
	}

	private void failPermanently(OutboxEventTask event, String safeError) {
		LOGGER.warn("Document indexing event {} cannot be retried: {}.", event.eventId(), safeError);
		outboxEventService.markFailed(event.eventId(), safeError, false);
	}
}
