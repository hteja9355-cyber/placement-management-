package com.campus.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.campus.placement.entity.Company;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.repository.CompanyDocumentRepository;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.OutboxEventRepository;
import com.campus.placement.service.CompanyDocumentService;
import com.campus.placement.service.OutboxEventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = {
		"app.security.jwt-secret=Outbox-Persistence-Test-Secret-Only-Not-For-Prod",
		"app.outbox.enabled=false"
})
class CompanyDocumentOutboxPersistenceTest {

	private static final Path UPLOAD_DIRECTORY = Path.of(
			System.getProperty("java.io.tmpdir"),
			"placement-outbox-persistence-" + UUID.randomUUID());

	@DynamicPropertySource
	static void configureUploadDirectory(DynamicPropertyRegistry registry) {
		registry.add("app.company-documents.upload-dir", UPLOAD_DIRECTORY::toString);
	}

	@Autowired
	private CompanyDocumentService companyDocumentService;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private CompanyDocumentRepository companyDocumentRepository;

	@Autowired
	private OutboxEventRepository outboxEventRepository;

	@Autowired
	private OutboxEventService outboxEventService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void uploadPersistsMetadataAndPendingIndexEvent() {
		Company company = new Company();
		company.setCompanyName("Outbox persistence test");
		company = companyRepository.saveAndFlush(company);
		MockMultipartFile pdf = new MockMultipartFile(
				"file",
				"policy.pdf",
				"application/pdf",
				"%PDF-1.7 outbox persistence".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

		var response = companyDocumentService.uploadDocument(company.getId(), pdf);

		var events = outboxEventRepository.findAll().stream()
				.filter(candidate -> candidate.getDocumentId().equals(response.id()))
				.toList();
		assertEquals(1, events.size());
		OutboxEvent event = events.get(0);
		assertEquals(OutboxEvent.EventType.INDEX_DOCUMENT, event.getEventType());
		assertEquals(OutboxEvent.Status.PENDING, event.getStatus());
		assertEquals(response.id(), event.getDocumentId());
		assertEquals(Long.toString(company.getId()), event.getCompanyId());
		assertNotNull(event.getNextAttemptAt());
		assertTrue(outboxEventService.findCandidateIds().contains(event.getId()));

		companyDocumentService.deleteDocument(response.id());

		var eventsAfterDelete = outboxEventRepository.findAll().stream()
				.filter(candidate -> candidate.getDocumentId().equals(response.id()))
				.toList();
		assertEquals(2, eventsAfterDelete.size());
		assertEquals(OutboxEvent.Status.CANCELLED, eventsAfterDelete.stream()
				.filter(candidate -> candidate.getEventType() == OutboxEvent.EventType.INDEX_DOCUMENT)
				.findFirst().orElseThrow().getStatus());
		OutboxEvent deletionEvent = eventsAfterDelete.stream()
				.filter(candidate -> candidate.getEventType() == OutboxEvent.EventType.DELETE_DOCUMENT)
				.findFirst().orElseThrow();
		assertEquals(OutboxEvent.Status.PENDING, deletionEvent.getStatus());
		assertTrue(outboxEventService.findCandidateIds().contains(deletionEvent.getId()));
		deletionEvent.setStatus(OutboxEvent.Status.BLOCKED);
		deletionEvent.setLastError("FastAPI document deletion by source document ID is not supported.");
		outboxEventRepository.saveAndFlush(deletionEvent);
		assertTrue(outboxEventService.findCandidateIds().contains(deletionEvent.getId()));
	}

	@Test
	void transactionRollbackAfterUploadRemovesPdfAndBothDatabaseRows() {
		Company company = createCompany();
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		var response = transaction.execute(status -> {
			var uploaded = companyDocumentService.uploadDocument(company.getId(), pdf());
			status.setRollbackOnly();
			return uploaded;
		});

		assertNotNull(response);
		assertTrue(companyDocumentRepository.findById(response.id()).isEmpty());
		assertFalse(Files.exists(Path.of(response.filePath())));
		assertTrue(outboxEventRepository.findAll().stream()
				.noneMatch(event -> event.getDocumentId().equals(response.id())));
	}

	@Test
	void transactionRollbackAfterDeleteRestoresPdfMetadataAndIndexEvent() {
		Company company = createCompany();
		var response = companyDocumentService.uploadDocument(company.getId(), pdf());
		Path pdfPath = Path.of(response.filePath());
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		transaction.executeWithoutResult(status -> {
			companyDocumentService.deleteDocument(response.id());
			status.setRollbackOnly();
		});

		assertTrue(companyDocumentRepository.findById(response.id()).isPresent());
		assertTrue(Files.exists(pdfPath));
		assertTrue(outboxEventRepository.findAll().stream()
				.filter(event -> event.getDocumentId().equals(response.id()))
				.noneMatch(event -> event.getEventType() == OutboxEvent.EventType.DELETE_DOCUMENT));
	}

	private Company createCompany() {
		Company company = new Company();
		company.setCompanyName("Outbox persistence " + UUID.randomUUID());
		return companyRepository.saveAndFlush(company);
	}

	private static MockMultipartFile pdf() {
		return new MockMultipartFile(
				"file",
				"policy.pdf",
				"application/pdf",
				"%PDF-1.7 outbox persistence".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
	}

	@AfterEach
	void removeUploadedFiles() throws IOException {
		if (!Files.exists(UPLOAD_DIRECTORY)) {
			return;
		}
		try (var files = Files.list(UPLOAD_DIRECTORY)) {
			for (Path file : files.toList()) {
				Files.deleteIfExists(file);
			}
		}
		Files.deleteIfExists(UPLOAD_DIRECTORY);
	}
}
