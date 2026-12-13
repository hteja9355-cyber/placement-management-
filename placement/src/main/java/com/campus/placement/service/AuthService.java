package com.campus.placement.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

import com.campus.placement.dto.AuthRegistrationRequestDTO;
import com.campus.placement.dto.AuthResponseDTO;
import com.campus.placement.dto.LoginRequestDTO;
import com.campus.placement.dto.UserResponseDTO;
import com.campus.placement.entity.Role;
import com.campus.placement.entity.Student;
import com.campus.placement.entity.User;
import com.campus.placement.exception.StudentNotFoundException;
import com.campus.placement.exception.UserAlreadyExistsException;
import com.campus.placement.repository.StudentRepository;
import com.campus.placement.repository.UserRepository;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

	private final UserRepository userRepository;

	private final StudentRepository studentRepository;

	private final PasswordEncoder passwordEncoder;

	private final AuthenticationManager authenticationManager;

	private final JwtService jwtService;

	public AuthService(UserRepository userRepository, StudentRepository studentRepository,
			PasswordEncoder passwordEncoder, AuthenticationManager authenticationManager, JwtService jwtService) {
		this.userRepository = userRepository;
		this.studentRepository = studentRepository;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.jwtService = jwtService;
	}

	@Transactional
	public UserResponseDTO registerStudent(AuthRegistrationRequestDTO request) {
		Student student = studentRepository.findById(request.getStudentId())
				.orElseThrow(() -> new StudentNotFoundException(request.getStudentId()));
		if (student.getEmail() == null || student.getEmail().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Student record must have an email address before account registration.");
		}

		String email = normalizeEmail(student.getEmail());
		if (!email.equals(normalizeEmail(request.getEmail()))
				|| !Objects.equals(student.getRollNumber(), request.getRollNumber().trim())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Student ID, email, and roll number must match an existing student record.");
		}
		if (userRepository.existsByEmailIgnoreCase(email) || userRepository.existsByStudentId(student.getId())) {
			throw new UserAlreadyExistsException("An account already exists for this email or student.");
		}
		if (request.getPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Password must not exceed 72 UTF-8 bytes for BCrypt.");
		}

		User user = new User();
		user.setEmail(email);
		user.setPassword(passwordEncoder.encode(request.getPassword()));
		user.setRole(Role.STUDENT);
		user.setStudent(student);

		try {
			return toUserResponse(userRepository.saveAndFlush(user));
		} catch (DataIntegrityViolationException exception) {
			throw new UserAlreadyExistsException("An account already exists for this email or student.");
		}
	}

	public AuthResponseDTO login(LoginRequestDTO request) {
		String email = normalizeEmail(request.getEmail());
		Authentication authentication = authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(email, request.getPassword()));
		CampusUserPrincipal principal = (CampusUserPrincipal) authentication.getPrincipal();
		String token = jwtService.generateToken(principal);
		return new AuthResponseDTO(token, jwtService.getTokenLifetimeSeconds(),
				new UserResponseDTO(principal.getUserId(), principal.getUsername(),
						principal.getRole(), principal.getStudentId()));
	}

	private UserResponseDTO toUserResponse(User user) {
		Long studentId = user.getStudent() == null ? null : user.getStudent().getId();
		return new UserResponseDTO(user.getId(), user.getEmail(), user.getRole(), studentId);
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}
}
