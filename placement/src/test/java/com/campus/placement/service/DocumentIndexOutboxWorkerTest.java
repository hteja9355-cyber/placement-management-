package com.campus.placement.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import com.campus.placement.entity.Company;
import com.campus.placement.entity.CompanyDocument;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.exception.RagClientException;
import com.campus.placement.repository.CompanyDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;

@ExtendWith(MockitoExtension.class)
class DocumentIndexOutboxWorkerTest {

	private static final String STORED_FILE_NAME = "11111111-1111-4111-8111-111111111111.pdf";

	private static final byte[] PDF_BYTES =
			"%PDF-1.7 policy".getBytes(java.nio.charset.StandardCharsets.UTF_8);

	@Mock
	private OutboxEventService outboxEventService;

	@Mock
	private CompanyDocumentRepository companyDocumentRepository;

	@Mock
	private RagClientService ragClientService;

	@TempDir
	private Path uploadDirectory;

	private DocumentIndexOutboxWorker worker;

	@BeforeEach
	void setUp() {
		worker = new DocumentIndexOutboxWorker(
				outboxEventService,
				companyDocumentRepository,
				ragClientService,
				DataSize.ofMegabytes(10));
	}

	@Test
	void successfulIndexingMarksEventCompletedAndDuplicateProcessingIsSkipped() throws IOException {
		OutboxEventTask task = task();
		CompanyDocument document = document(uploadDirectory.resolve(STORED_FILE_NAME));
		Files.write(Path.of(document.getFilePath()), PDF_BYTES);
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(task), Optional.empty());
		when(companyDocumentRepository.findById(42L)).thenReturn(Optional.of(document));

		worker.processEvent(1L);
		worker.processEvent(1L);

		verify(ragClientService).indexDocument(
				eq("101"), eq("42"), eq(STORED_FILE_NAME),
				argThat(bytes -> Arrays.equals(
						bytes, PDF_BYTES)));
		verify(outboxEventService).markCompleted(1L);
	}

	@Test
	void failedRagRequestIsRecordedAsRetryable() throws IOException {
		OutboxEventTask task = task();
		CompanyDocument document = document(uploadDirectory.resolve(STORED_FILE_NAME));
		Files.write(Path.of(document.getFilePath()), PDF_BYTES);
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(task));
		when(companyDocumentRepository.findById(42L)).thenReturn(Optional.of(document));
		when(ragClientService.indexDocument(any(), any(), any(), any(byte[].class)))
				.thenThrow(new RagClientException("private response", HttpStatus.SERVICE_UNAVAILABLE));

		worker.processEvent(1L);

		verify(outboxEventService).markFailed(1L, "RAG indexing failed (HTTP 503).", true);
		verify(outboxEventService, never()).markCompleted(1L);
	}

	@Test
	void missingPdfIsRecordedAsPermanentFailure() {
		OutboxEventTask task = task();
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(task));
		when(companyDocumentRepository.findById(42L))
				.thenReturn(Optional.of(document(uploadDirectory.resolve(STORED_FILE_NAME))));
		when(companyDocumentRepository.existsById(42L)).thenReturn(true);

		worker.processEvent(1L);

		verify(outboxEventService).markFailed(1L, "The stored PDF file is missing.", false);
		verify(outboxEventService, never()).markCompleted(1L);
		verifyNoInteractions(ragClientService);
	}

	@Test
	void deletedMetadataCancelsIndexEvent() {
		OutboxEventTask task = task();
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(task));
		when(companyDocumentRepository.findById(42L)).thenReturn(Optional.empty());

		worker.processEvent(1L);

		verify(outboxEventService).markCancelled(
				1L, "The company document was deleted before indexing.");
		verifyNoInteractions(ragClientService);
		verify(companyDocumentRepository, never()).existsById(42L);
	}

	@Test
	void successfulDeletionDoesNotRequireDocumentMetadataOrPdfFile() {
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(deletionTask()));

		worker.processEvent(1L);

		verify(ragClientService).deleteIndexedDocument(42L);
		verify(outboxEventService).markCompleted(1L);
		verifyNoInteractions(companyDocumentRepository);
	}

	@Test
	void temporaryDeletionFailureIsRecordedAsRetryable() {
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(deletionTask()));
		doThrow(new RagClientException("private response", HttpStatus.SERVICE_UNAVAILABLE))
				.when(ragClientService).deleteIndexedDocument(42L);

		worker.processEvent(1L);

		verify(outboxEventService).markFailed(1L, "RAG document deletion failed (HTTP 503).", true);
		verify(outboxEventService, never()).markCompleted(1L);
	}

	@Test
	void duplicateDeletionProcessingIsSafeAndSkippedAfterClaimIsGone() {
		when(outboxEventService.claim(1L)).thenReturn(Optional.of(deletionTask()), Optional.empty());

		worker.processEvent(1L);
		worker.processEvent(1L);

		verify(ragClientService).deleteIndexedDocument(42L);
		verify(outboxEventService).markCompleted(1L);
	}

	private static OutboxEventTask task() {
		return new OutboxEventTask(1L, 42L, "101", 1, OutboxEvent.EventType.INDEX_DOCUMENT);
	}

	private static OutboxEventTask deletionTask() {
		return new OutboxEventTask(1L, 42L, "101", 1, OutboxEvent.EventType.DELETE_DOCUMENT);
	}

	private static CompanyDocument document(Path filePath) {
		Company company = new Company();
		company.setId(101L);
		CompanyDocument document = new CompanyDocument();
		document.setId(42L);
		document.setCompany(company);
		document.setStoredFileName(STORED_FILE_NAME);
		document.setFilePath(filePath.toString());
		document.setFileSize((long) PDF_BYTES.length);
		return document;
	}
}
