package com.campus.placement.controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.placement.dto.StudentRegistrationRequest;
import com.campus.placement.entity.Student;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.service.StudentService;

@RestController
@RequestMapping("/api/v1/students")
public class StudentController {

	private final StudentService studentService;

	public StudentController(StudentService studentService) {
		this.studentService = studentService;
	}

	@PostMapping
	public ResponseEntity<Student> registerStudent(@Valid @RequestBody StudentRegistrationRequest request) {
		Student savedStudent = studentService.registerStudent(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(savedStudent);
	}

	@GetMapping
	public ResponseEntity<List<Student>> getAllStudents() {
		return ResponseEntity.ok(studentService.getAllStudents());
	}

	@GetMapping("/me")
	public ResponseEntity<Student> getMyProfile(@AuthenticationPrincipal CampusUserPrincipal principal) {
		return ResponseEntity.ok(studentService.getStudentById(principal.getStudentId()));
	}

	@GetMapping("/{id}")
	public ResponseEntity<Student> getStudentById(@PathVariable Long id) {
		return ResponseEntity.ok(studentService.getStudentById(id));
	}

	@PutMapping("/{id}")
	public ResponseEntity<Student> updateStudent(@PathVariable Long id,
			@Valid @RequestBody StudentRegistrationRequest request) {
		return ResponseEntity.ok(studentService.updateStudent(id, request));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteStudent(@PathVariable Long id) {
		studentService.deleteStudent(id);
		return ResponseEntity.noContent().build();
	}
}