package com.campus.placement.controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.placement.dto.PlacementDriveRequestDTO;
import com.campus.placement.entity.PlacementDrive;
import com.campus.placement.service.PlacementDriveService;

@RestController
@RequestMapping("/api/v1/placement-drives")
public class PlacementDriveController {

	private final PlacementDriveService placementDriveService;

	public PlacementDriveController(PlacementDriveService placementDriveService) {
		this.placementDriveService = placementDriveService;
	}

	@PostMapping
	public ResponseEntity<PlacementDrive> createPlacementDrive(
			@Valid @RequestBody PlacementDriveRequestDTO request) {
		PlacementDrive savedPlacementDrive = placementDriveService.createPlacementDrive(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(savedPlacementDrive);
	}

	@GetMapping
	public ResponseEntity<List<PlacementDrive>> getAllPlacementDrives() {
		return ResponseEntity.ok(placementDriveService.getAllPlacementDrives());
	}

	@GetMapping("/{id}")
	public ResponseEntity<PlacementDrive> getPlacementDriveById(@PathVariable Long id) {
		return ResponseEntity.ok(placementDriveService.getPlacementDriveById(id));
	}

	@PutMapping("/{id}")
	public ResponseEntity<PlacementDrive> updatePlacementDrive(@PathVariable Long id,
			@Valid @RequestBody PlacementDriveRequestDTO request) {
		return ResponseEntity.ok(placementDriveService.updatePlacementDrive(id, request));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deletePlacementDrive(@PathVariable Long id) {
		placementDriveService.deletePlacementDrive(id);
		return ResponseEntity.noContent().build();
	}
}
