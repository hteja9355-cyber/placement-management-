package com.campus.placement.service;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.campus.placement.dto.CompanyDocumentResponseDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.entity.CompanyDocument;
import com.campus.placement.entity.OutboxEvent;
import com.campus.placement.exception.CompanyDocumentNotFoundException;
import com.campus.placement.exception.CompanyNotFoundException;
import com.campus.placement.repository.CompanyDocumentRepository;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
@Service
public class CompanyDocumentService {
	private static final Logger LOGGER = LoggerFactory.getLogger(CompanyDocumentService.class);

	private static final int PDF_HEADER_SEARCH_BYTES = 1024;
	private static final byte[] PDF_HEADER = "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
	private static final String STORED_FILE_NAME_PATTERN =
			"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.pdf";
	private final CompanyDocumentRepository companyDocumentRepository;
	private final CompanyRepository companyRepository;
	private final OutboxEventRepository outboxEventRepository;
	private final Path uploadDirectory;
	private final long maximumUploadSize;
	public CompanyDocumentService(CompanyDocumentRepository companyDocumentRepository,
			CompanyRepository companyRepository,
			OutboxEventRepository outboxEventRepository,
			@Value("${app.company-documents.upload-dir:${user.home}/campus-placement/company-documents}") String uploadDirectory,
			@Value("${app.company-documents.max-file-size:10MB}") DataSize maximumUploadSize) {
		this.companyDocumentRepository = companyDocumentRepository;
		this.companyRepository = companyRepository;
		this.outboxEventRepository = outboxEventRepository;
		this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
		this.maximumUploadSize = maximumUploadSize.toBytes();
		if (this.maximumUploadSize <= 0) {
			throw new IllegalArgumentException("The maximum company document upload size must be positive.");
		}
	}
	@Transactional
	public CompanyDocumentResponseDTO uploadDocument(Long companyId, MultipartFile file) {
		Company company = companyRepository.findById(companyId)
				.orElseThrow(() -> new CompanyNotFoundException(companyId));
		validateUpload(file);
		String storedFileName = UUID.randomUUID() + ".pdf";
		Path storedFilePath = null;
		try {
			Files.createDirectories(uploadDirectory);
			storedFilePath = uploadDirectory.resolve(storedFileName);
			long fileSize = writePdfFile(file, storedFilePath);
			registerRollbackCleanup(storedFilePath);
			CompanyDocument document = new CompanyDocument();
			document.setCompany(company);
			document.setOriginalFileName(originalFileName(file));
			document.setStoredFileName(storedFileName);
			document.setFilePath(storedFilePath.toString());
			document.setContentType(MediaType.APPLICATION_PDF_VALUE);
			document.setFileSize(fileSize);
			document.setUploadedAt(LocalDateTime.now());
			CompanyDocument savedDocument = companyDocumentRepository.saveAndFlush(document);
			outboxEventRepository.saveAndFlush(createOutboxEvent(
					savedDocument, OutboxEvent.EventType.INDEX_DOCUMENT, OutboxEvent.Status.PENDING));
			return toResponse(savedDocument);
		} catch (IOException exception) {
			cleanupAfterFailure(storedFilePath, exception);
			throw storageFailure("Unable to store the company document.", exception);
		} catch (RuntimeException exception) {
			cleanupAfterFailure(storedFilePath, exception);
			throw exception;
		}
	}
	@Transactional(readOnly = true)
	public List<CompanyDocumentResponseDTO> getAllDocuments() {
		return companyDocumentRepository.findAllByOrderByUploadedAtDesc().stream()
				.map(CompanyDocumentService::toResponse)
				.toList();
	}
	@Transactional(readOnly = true)
	public List<CompanyDocumentResponseDTO> getDocumentsByCompany(Long companyId) {
		if (!companyRepository.existsById(companyId)) {
			throw new CompanyNotFoundException(companyId);
		}
		return companyDocumentRepository.findAllByCompany_IdOrderByUploadedAtDesc(companyId).stream()
				.map(CompanyDocumentService::toResponse)
				.toList();
	}
	@Transactional(readOnly = true)
	public CompanyDocumentResponseDTO getDocument(Long id) {
		return companyDocumentRepository.findById(id)
				.map(CompanyDocumentService::toResponse)
				.orElseThrow(() -> new CompanyDocumentNotFoundException(id));
	}

	@Transactional
	public void deleteDocument(Long id) {
		CompanyDocument document = companyDocumentRepository.findById(id)
				.orElseThrow(() -> new CompanyDocumentNotFoundException(id));
		Path filePath = storedFilePath(document);
		Path stagedFilePath = filePath.resolveSibling(filePath.getFileName() + ".deleting-" + UUID.randomUUID());
		boolean fileStaged = false;

		try {
			if (Files.exists(filePath)) {
				moveFile(filePath, stagedFilePath);
				fileStaged = true;
			}
			LocalDateTime now = LocalDateTime.now();
			outboxEventRepository.cancelPendingIndexEvents(
					document.getId(),
					OutboxEvent.EventType.INDEX_DOCUMENT,
					OutboxEvent.Status.PENDING,
					OutboxEvent.Status.CANCELLED,
					"The company document was deleted before indexing.",
					now);
			OutboxEvent deleteEvent = createOutboxEvent(
					document, OutboxEvent.EventType.DELETE_DOCUMENT, OutboxEvent.Status.PENDING);
			outboxEventRepository.saveAndFlush(deleteEvent);
			companyDocumentRepository.delete(document);
			companyDocumentRepository.flush();
			if (fileStaged) {
				if (!registerDeleteCompensation(stagedFilePath, filePath)) {
					Files.delete(stagedFilePath);
				}
			}
		} catch (IOException exception) {
			restoreStagedFile(fileStaged, stagedFilePath, filePath, exception);
			throw storageFailure("Unable to delete the company document file.", exception);
		} catch (RuntimeException exception) {
			restoreStagedFile(fileStaged, stagedFilePath, filePath, exception);
			throw exception;
		}
	}

	private void validateUpload(MultipartFile file) {
		if (file == null || file.isEmpty() || file.getSize() == 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file must not be empty.");
		}
		if (file.getSize() > maximumUploadSize) {
			throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
					"The uploaded file exceeds the configured maximum size.");
		}
	}

	private long writePdfFile(MultipartFile file, Path destination) throws IOException {
		try (InputStream input = file.getInputStream();
				OutputStream output = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW,
						StandardOpenOption.WRITE)) {
			byte[] prefix = input.readNBytes(PDF_HEADER_SEARCH_BYTES);
			if (!containsPdfHeader(prefix)) {
				throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
						"Only PDF files are supported.");
			}

			long written = prefix.length;
			if (written > maximumUploadSize) {
				throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
						"The uploaded file exceeds the configured maximum size.");
			}
			output.write(prefix);
			byte[] buffer = new byte[8192];
			int bytesRead;
			while ((bytesRead = input.read(buffer)) != -1) {
				written += bytesRead;
				if (written > maximumUploadSize) {
					throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
							"The uploaded file exceeds the configured maximum size.");
				}
				output.write(buffer, 0, bytesRead);
			}
			return written;
		}
	}

	private static boolean containsPdfHeader(byte[] prefix) {
		for (int start = 0; start <= prefix.length - PDF_HEADER.length; start++) {
			boolean matches = true;
			for (int index = 0; index < PDF_HEADER.length; index++) {
				if (prefix[start + index] != PDF_HEADER[index]) {
					matches = false;
					break;
				}
			}
			if (matches) {
				return true;
			}
		}
		return false;
	}

	private static String originalFileName(MultipartFile file) {
		String originalFileName = file.getOriginalFilename();
		return originalFileName == null || originalFileName.isBlank() ? "unnamed.pdf" : originalFileName;
	}

	private Path storedFilePath(CompanyDocument document) {
		Path storedFileName = Path.of(document.getStoredFileName());
		if (storedFileName.isAbsolute() || storedFileName.getNameCount() != 1
				|| !storedFileName.toString().matches(STORED_FILE_NAME_PATTERN)) {
			throw storageFailure("The stored company document path is invalid.", null);
		}
		Path storedPath = Path.of(document.getFilePath()).toAbsolutePath().normalize();
		if (!storedFileName.equals(storedPath.getFileName()) || storedPath.getParent() == null) {
			throw storageFailure("The stored company document path is invalid.", null);
		}
		return storedPath;
	}

	private static void moveFile(Path source, Path destination) throws IOException {
		try {
			Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException exception) {
			Files.move(source, destination);
		}
	}

	private static void cleanupAfterFailure(Path filePath, RuntimeException originalException) {
		if (filePath == null) {
			return;
		}
		try {
			Files.deleteIfExists(filePath);
		} catch (IOException cleanupException) {
			originalException.addSuppressed(cleanupException);
		}
	}

	private static void cleanupAfterFailure(Path filePath, IOException originalException) {
		if (filePath == null) {
			return;
		}
		try {
			Files.deleteIfExists(filePath);
		} catch (IOException cleanupException) {
			originalException.addSuppressed(cleanupException);
		}
	}

	private static void restoreStagedFile(boolean fileStaged, Path stagedFilePath, Path filePath,
			Exception originalException) {
		if (!fileStaged || !Files.exists(stagedFilePath)) {
			return;
		}
		try {
			moveFile(stagedFilePath, filePath);
		} catch (IOException restoreException) {
			originalException.addSuppressed(restoreException);
		}
	}

	private static void registerRollbackCleanup(Path filePath) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status != TransactionSynchronization.STATUS_COMMITTED) {
					try {
						Files.deleteIfExists(filePath);
					} catch (IOException exception) {
						LOGGER.error("Unable to clean an uploaded PDF after database rollback.");
					}
				}
			}
		});
	}

	private static boolean registerDeleteCompensation(Path stagedFilePath, Path originalFilePath) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return false;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				try {
					if (status == TransactionSynchronization.STATUS_COMMITTED) {
						Files.deleteIfExists(stagedFilePath);
					} else if (Files.exists(stagedFilePath)) {
						moveFile(stagedFilePath, originalFilePath);
					}
				} catch (IOException exception) {
					LOGGER.error("Unable to finalize company PDF file cleanup after transaction completion.");
				}
			}
		});
		return true;
	}

	private static ResponseStatusException storageFailure(String message, Exception cause) {
		if (cause == null) {
			return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, message);
		}
		return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, message, cause);
	}

	private static OutboxEvent createOutboxEvent(
			CompanyDocument document, OutboxEvent.EventType eventType, OutboxEvent.Status status) {
		LocalDateTime now = LocalDateTime.now();
		OutboxEvent event = new OutboxEvent();
		event.setEventType(eventType);
		event.setStatus(status);
		event.setDocumentId(document.getId());
		event.setCompanyId(Long.toString(document.getCompany().getId()));
		event.setAttemptCount(0);
		event.setNextAttemptAt(now);
		event.setCreatedAt(now);
		event.setUpdatedAt(now);
		return event;
	}

	private static CompanyDocumentResponseDTO toResponse(CompanyDocument document) {
		return new CompanyDocumentResponseDTO(
				document.getId(),
				document.getCompany().getId(),
				document.getOriginalFileName(),
				document.getStoredFileName(),
				document.getFilePath(),
				document.getContentType(),
				document.getFileSize(),
				document.getUploadedAt());
	}
}
