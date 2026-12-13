package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;

import com.campus.placement.entity.Company;
import com.campus.placement.entity.CompanyDocument;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.exception.CompanyDocumentNotFoundException;
import com.campus.placement.repository.CompanyDocumentRepository;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CompanyDocumentServiceTest {

	private static final byte[] PDF_CONTENT = "%PDF-1.7 test document".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

	@Mock
	private CompanyDocumentRepository companyDocumentRepository;

	@Mock
	private CompanyRepository companyRepository;

	@Mock
	private OutboxEventRepository outboxEventRepository;

	@TempDir
	private Path uploadDirectory;

	private CompanyDocumentService companyDocumentService;

	@BeforeEach
	void setUp() {
		companyDocumentService = new CompanyDocumentService(companyDocumentRepository, companyRepository,
				outboxEventRepository,
				uploadDirectory.toString(), DataSize.ofMegabytes(10));
	}

	@Test
	void uploadStoresPdfWithGeneratedNameAndPersistsMetadata() throws IOException {
		Company company = company();
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
		when(companyDocumentRepository.saveAndFlush(any(CompanyDocument.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));
		MockMultipartFile file = new MockMultipartFile("file", "company-policy.pdf", "application/pdf", PDF_CONTENT);

		var response = companyDocumentService.uploadDocument(1L, file);

		assertEquals(1L, response.companyId());
		assertEquals("company-policy.pdf", response.originalFileName());
		assertEquals("application/pdf", response.contentType());
		assertEquals((long) PDF_CONTENT.length, response.fileSize());
		assertTrue(response.storedFileName().matches("[0-9a-f-]{36}\\.pdf"));
		assertTrue(Files.exists(Path.of(response.filePath())));
		assertFalse(response.storedFileName().contains("company-policy"));
		verify(companyDocumentRepository).saveAndFlush(any(CompanyDocument.class));
		verify(outboxEventRepository).saveAndFlush(any(OutboxEvent.class));
	}

	@Test
	void uploadRejectsEmptyFile() {
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company()));
		MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> companyDocumentService.uploadDocument(1L, file));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(companyDocumentRepository, never()).saveAndFlush(any(CompanyDocument.class));
	}

	@Test
	void uploadRejectsNonPdfContent() {
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company()));
		MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", "not a PDF".getBytes());

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> companyDocumentService.uploadDocument(1L, file));

		assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, exception.getStatusCode());
		try (var files = Files.list(uploadDirectory)) {
			assertEquals(0, files.count());
		} catch (IOException exceptionFromListing) {
			throw new AssertionError(exceptionFromListing);
		}
	}

	@Test
	void uploadRejectsFilesAboveConfiguredLimit() {
		companyDocumentService = new CompanyDocumentService(companyDocumentRepository, companyRepository,
				outboxEventRepository, uploadDirectory.toString(), DataSize.ofBytes(PDF_CONTENT.length - 1));
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company()));
		MockMultipartFile file = new MockMultipartFile("file", "company-policy.pdf", "application/pdf", PDF_CONTENT);

		ResponseStatusException exception = assertThrows(ResponseStatusException.class,
				() -> companyDocumentService.uploadDocument(1L, file));

		assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, exception.getStatusCode());
		verify(companyDocumentRepository, never()).saveAndFlush(any(CompanyDocument.class));
	}

	@Test
	void uploadRemovesStoredFileWhenMetadataPersistenceFails() throws IOException {
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company()));
		when(companyDocumentRepository.saveAndFlush(any(CompanyDocument.class)))
				.thenThrow(new IllegalStateException("database unavailable"));
		MockMultipartFile file = new MockMultipartFile("file", "company-policy.pdf", "application/pdf", PDF_CONTENT);

		assertThrows(IllegalStateException.class, () -> companyDocumentService.uploadDocument(1L, file));

		try (var files = Files.list(uploadDirectory)) {
			assertEquals(0, files.count());
		}
	}

	@Test
	void uploadRemovesStoredFileWhenOutboxPersistenceFails() throws IOException {
		when(companyRepository.findById(1L)).thenReturn(Optional.of(company()));
		when(companyDocumentRepository.saveAndFlush(any(CompanyDocument.class)))
				.thenAnswer(invocation -> {
					CompanyDocument document = invocation.getArgument(0);
					document.setId(42L);
					return document;
				});
		when(outboxEventRepository.saveAndFlush(any(OutboxEvent.class)))
				.thenThrow(new IllegalStateException("database unavailable"));
		MockMultipartFile file = new MockMultipartFile("file", "company-policy.pdf", "application/pdf", PDF_CONTENT);

		assertThrows(IllegalStateException.class, () -> companyDocumentService.uploadDocument(1L, file));

		try (var files = Files.list(uploadDirectory)) {
			assertEquals(0, files.count());
		}
	}

	@Test
	void deleteRemovesStoredFileAndMetadata() throws IOException {
		CompanyDocument document = document("11111111-1111-4111-8111-111111111111.pdf");
		Path storedFile = uploadDirectory.resolve(document.getStoredFileName());
		document.setFilePath(storedFile.toString());
		Files.write(storedFile, PDF_CONTENT);
		when(companyDocumentRepository.findById(1L)).thenReturn(Optional.of(document));

		companyDocumentService.deleteDocument(1L);

		assertFalse(Files.exists(storedFile));
		verify(companyDocumentRepository).delete(document);
		verify(companyDocumentRepository).flush();
		ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outboxEventRepository).saveAndFlush(eventCaptor.capture());
		assertEquals(OutboxEvent.EventType.DELETE_DOCUMENT, eventCaptor.getValue().getEventType());
		assertEquals(OutboxEvent.Status.PENDING, eventCaptor.getValue().getStatus());
		assertEquals(1L, eventCaptor.getValue().getDocumentId());
		assertEquals("1", eventCaptor.getValue().getCompanyId());
		verify(outboxEventRepository).cancelPendingIndexEvents(
				eq(1L),
				eq(OutboxEvent.EventType.INDEX_DOCUMENT),
				eq(OutboxEvent.Status.PENDING),
				eq(OutboxEvent.Status.CANCELLED),
				eq("The company document was deleted before indexing."),
				any(LocalDateTime.class));
	}

	@Test
	void deleteUsesPersistedPathWhenUploadDirectoryHasChanged() throws IOException {
		Path previousUploadDirectory = Files.createDirectory(uploadDirectory.resolve("previous-location"));
		CompanyDocument document = document("33333333-3333-4333-8333-333333333333.pdf");
		Path storedFile = previousUploadDirectory.resolve(document.getStoredFileName());
		document.setFilePath(storedFile.toString());
		Files.write(storedFile, PDF_CONTENT);
		when(companyDocumentRepository.findById(1L)).thenReturn(Optional.of(document));

		companyDocumentService.deleteDocument(1L);

		assertFalse(Files.exists(storedFile));
		verify(companyDocumentRepository).delete(document);
	}

	@Test
	void deleteRestoresStoredFileWhenMetadataDeletionFails() throws IOException {
		CompanyDocument document = document("22222222-2222-4222-8222-222222222222.pdf");
		Path storedFile = uploadDirectory.resolve(document.getStoredFileName());
		document.setFilePath(storedFile.toString());
		Files.write(storedFile, PDF_CONTENT);
		when(companyDocumentRepository.findById(1L)).thenReturn(Optional.of(document));
		doThrow(new IllegalStateException("database unavailable")).when(companyDocumentRepository).flush();

		assertThrows(IllegalStateException.class, () -> companyDocumentService.deleteDocument(1L));

		assertTrue(Files.exists(storedFile));
		try (var files = Files.list(uploadDirectory)) {
			assertEquals(1, files.count());
		}
	}

	@Test
	void deleteRejectsMissingDocument() {
		when(companyDocumentRepository.findById(1L)).thenReturn(Optional.empty());

		assertThrows(CompanyDocumentNotFoundException.class, () -> companyDocumentService.deleteDocument(1L));
		verify(companyDocumentRepository, never()).delete(any(CompanyDocument.class));
	}

	private static Company company() {
		Company company = new Company();
		company.setId(1L);
		company.setCompanyName("Example Company");
		return company;
	}

	private CompanyDocument document(String storedFileName) {
		CompanyDocument document = new CompanyDocument();
		document.setId(1L);
		document.setCompany(company());
		document.setStoredFileName(storedFileName);
		document.setFilePath(uploadDirectory.resolve(storedFileName).toString());
		return document;
	}
}
