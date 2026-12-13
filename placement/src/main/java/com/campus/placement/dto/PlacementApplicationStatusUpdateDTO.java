package com.campus.placement.dto;

import jakarta.validation.constraints.NotBlank;

public class PlacementApplicationStatusUpdateDTO {

	@NotBlank
	private String status;

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}
}
