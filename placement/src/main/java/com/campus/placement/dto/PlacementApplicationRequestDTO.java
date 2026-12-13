package com.campus.placement.dto;

import jakarta.validation.constraints.NotNull;

public class PlacementApplicationRequestDTO {

	@NotNull
	private Long studentId;

	@NotNull
	private Long placementDriveId;

	public Long getStudentId() {
		return studentId;
	}

	public void setStudentId(Long studentId) {
		this.studentId = studentId;
	}

	public Long getPlacementDriveId() {
		return placementDriveId;
	}

	public void setPlacementDriveId(Long placementDriveId) {
		this.placementDriveId = placementDriveId;
	}
}
