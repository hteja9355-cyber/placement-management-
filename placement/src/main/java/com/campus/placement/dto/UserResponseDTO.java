package com.campus.placement.dto;

import com.campus.placement.entity.Role;

public class UserResponseDTO {

	private final Long id;

	private final String email;

	private final Role role;

	private final Long studentId;

	public UserResponseDTO(Long id, String email, Role role, Long studentId) {
		this.id = id;
		this.email = email;
		this.role = role;
		this.studentId = studentId;
	}

	public Long getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public Role getRole() {
		return role;
	}

	public Long getStudentId() {
		return studentId;
	}
}
