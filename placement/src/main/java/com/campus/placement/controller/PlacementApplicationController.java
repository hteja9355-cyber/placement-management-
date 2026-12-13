package com.campus.placement.controller;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.campus.placement.dto.PlacementApplicationRequestDTO;
import com.campus.placement.dto.PlacementApplicationStatusUpdateDTO;
import com.campus.placement.entity.PlacementApplication;
import com.campus.placement.exception.StudentNotEligibleException;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.service.PlacementApplicationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/applications")
public class PlacementApplicationController {

	private final PlacementApplicationService placementApplicationService;

	public PlacementApplicationController(PlacementApplicationService placementApplicationService) {
		this.placementApplicationService = placementApplicationService;
	}

	@PostMapping
	public ResponseEntity<PlacementApplication> applyForPlacementDrive(
			@Valid @RequestBody PlacementApplicationRequestDTO request,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		if (!principal.isAdmin()) {
			requireStudentOwnership(request.getStudentId(), principal);
		}
		PlacementApplication application = placementApplicationService.applyForPlacementDrive(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(application);
	}

	@ExceptionHandler(StudentNotEligibleException.class)
	public ResponseEntity<Map<String, String>> handleStudentNotEligible(StudentNotEligibleException exception) {
		return ResponseEntity.badRequest().body(Map.of("message", exception.getMessage()));
	}

	@GetMapping
	public ResponseEntity<List<PlacementApplication>> getAllApplications() {
		return ResponseEntity.ok(placementApplicationService.getAllApplications());
	}

	@GetMapping("/{id}")
	public ResponseEntity<PlacementApplication> getApplicationById(@PathVariable Long id,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		PlacementApplication application = placementApplicationService.getApplicationById(id);
		requireStudentOwnership(application.getStudent().getId(), principal);
		return ResponseEntity.ok(application);
	}

	@GetMapping("/mine")
	public ResponseEntity<List<PlacementApplication>> getMyApplications(
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		return ResponseEntity.ok(
				placementApplicationService.getApplicationsByStudentId(principal.getStudentId()));
	}

	@GetMapping("/student/{studentId}")
	public ResponseEntity<List<PlacementApplication>> getApplicationsByStudent(@PathVariable Long studentId,
			@AuthenticationPrincipal CampusUserPrincipal principal) {
		requireStudentOwnership(studentId, principal);
		return ResponseEntity.ok(placementApplicationService.getApplicationsByStudentId(studentId));
	}

	@GetMapping("/drive/{driveId}")
	public ResponseEntity<List<PlacementApplication>> getApplicationsByPlacementDrive(@PathVariable Long driveId) {
		return ResponseEntity.ok(placementApplicationService.getApplicationsByPlacementDriveId(driveId));
	}

	@PatchMapping("/{id}/status")
	public ResponseEntity<PlacementApplication> updateApplicationStatus(@PathVariable Long id,
			@Valid @RequestBody PlacementApplicationStatusUpdateDTO request) {
		return ResponseEntity.ok(placementApplicationService.updateApplicationStatus(id, request));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteApplication(@PathVariable Long id) {
		placementApplicationService.deleteApplication(id);
		return ResponseEntity.noContent().build();
	}

	private void requireStudentOwnership(Long studentId, CampusUserPrincipal principal) {
		if (!principal.isAdmin() && !Objects.equals(principal.getStudentId(), studentId)) {
			throw new AccessDeniedException("Students may only access their own records.");
		}
	}
}
