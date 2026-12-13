package com.campus.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
		"app.security.jwt-secret=Outbox-Transaction-Test-Secret-Only-Not-For-Prod",
		"app.outbox.enabled=false"
})
class CompanyDocumentOutboxTransactionTest {

	private static final Path UPLOAD_DIRECTORY = Path.of(
			System.getProperty("java.io.tmpdir"),
			"placement-outbox-rollback-" + UUID.randomUUID());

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

	@MockitoBean
	private OutboxEventRepository outboxEventRepository;

	@Test
	void outboxFailureRollsBackDocumentMetadataAndRemovesTheStoredPdf() throws IOException {
		Company company = new Company();
		company.setCompanyName("Outbox rollback test");
		company = companyRepository.saveAndFlush(company);
		when(outboxEventRepository.saveAndFlush(any(OutboxEvent.class)))
				.thenThrow(new IllegalStateException("outbox unavailable"));
		MockMultipartFile pdf = new MockMultipartFile(
				"file",
				"policy.pdf",
				"application/pdf",
				"%PDF-1.7 transaction test".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

		Long companyId = company.getId();
		assertThrows(IllegalStateException.class,
				() -> companyDocumentService.uploadDocument(companyId, pdf));

		assertEquals(0, companyDocumentRepository.count());
		if (Files.exists(UPLOAD_DIRECTORY)) {
			try (var files = Files.list(UPLOAD_DIRECTORY)) {
				assertEquals(0, files.count());
			}
		}
	}

	@AfterAll
	static void removeUploadDirectory() throws IOException {
		Files.deleteIfExists(UPLOAD_DIRECTORY);
	}
}
