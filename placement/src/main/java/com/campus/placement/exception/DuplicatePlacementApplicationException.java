package com.campus.placement.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicatePlacementApplicationException extends RuntimeException {

	public DuplicatePlacementApplicationException(Long studentId, Long placementDriveId) {
		super("Student " + studentId + " has already applied to placement drive " + placementDriveId + ".");
	}
}
