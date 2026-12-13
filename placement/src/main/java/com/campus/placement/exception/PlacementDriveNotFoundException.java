package com.campus.placement.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class PlacementDriveNotFoundException extends RuntimeException {

	public PlacementDriveNotFoundException(Long id) {
		super("Placement drive not found with id: " + id);
	}
}
