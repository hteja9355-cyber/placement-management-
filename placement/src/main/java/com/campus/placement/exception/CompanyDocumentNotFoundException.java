package com.campus.placement.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class CompanyDocumentNotFoundException extends RuntimeException {

	public CompanyDocumentNotFoundException(Long id) {
		super("Company document not found with id: " + id);
	}
}
