package com.campus.placement.controller;

import java.util.List;

import com.campus.placement.dto.CompanyDocumentResponseDTO;
import com.campus.placement.service.CompanyDocumentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/company-documents")
public class CompanyDocumentController {

	private final CompanyDocumentService companyDocumentService;

	public CompanyDocumentController(CompanyDocumentService companyDocumentService) {
		this.companyDocumentService = companyDocumentService;
	}

	@PostMapping("/upload")
	public ResponseEntity<CompanyDocumentResponseDTO> uploadDocument(
			@RequestParam("companyId") Long companyId,
			@RequestParam("file") MultipartFile file) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(companyDocumentService.uploadDocument(companyId, file));
	}

	@GetMapping
	public ResponseEntity<List<CompanyDocumentResponseDTO>> getAllDocuments() {
		return ResponseEntity.ok(companyDocumentService.getAllDocuments());
	}

	@GetMapping("/company/{companyId}")
	public ResponseEntity<List<CompanyDocumentResponseDTO>> getDocumentsByCompany(@PathVariable Long companyId) {
		return ResponseEntity.ok(companyDocumentService.getDocumentsByCompany(companyId));
	}

	@GetMapping("/{id}")
	public ResponseEntity<CompanyDocumentResponseDTO> getDocument(@PathVariable Long id) {
		return ResponseEntity.ok(companyDocumentService.getDocument(id));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteDocument(@PathVariable Long id) {
		companyDocumentService.deleteDocument(id);
		return ResponseEntity.noContent().build();
	}
}
