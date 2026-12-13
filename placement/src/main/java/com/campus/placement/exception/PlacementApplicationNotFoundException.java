package com.campus.placement.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class PlacementApplicationNotFoundException extends RuntimeException {

	public PlacementApplicationNotFoundException(Long id) {
		super("Placement application not found with id: " + id);
	}
}
