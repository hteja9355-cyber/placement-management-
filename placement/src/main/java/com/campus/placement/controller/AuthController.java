package com.campus.placement.controller;

import java.util.Map;

import com.campus.placement.dto.AuthRegistrationRequestDTO;
import com.campus.placement.dto.AuthResponseDTO;
import com.campus.placement.dto.LoginRequestDTO;
import com.campus.placement.dto.UserResponseDTO;
import com.campus.placement.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@PostMapping("/register")
	public ResponseEntity<UserResponseDTO> registerStudent(
			@Valid @RequestBody AuthRegistrationRequestDTO request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerStudent(request));
	}

	@PostMapping("/login")
	public ResponseEntity<?> login(@Valid @RequestBody LoginRequestDTO request) {
		try {
			return ResponseEntity.ok(authService.login(request));
		} catch (AuthenticationException exception) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("message", "Invalid email or password."));
		}
	}
}
