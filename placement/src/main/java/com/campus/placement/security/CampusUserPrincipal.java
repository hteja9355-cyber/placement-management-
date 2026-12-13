package com.campus.placement.security;

import java.util.Collection;
import java.util.List;

import com.campus.placement.entity.Role;
import com.campus.placement.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class CampusUserPrincipal implements UserDetails {

	private final Long userId;

	private final String email;

	private final String password;

	private final Role role;

	private final Long studentId;

	public CampusUserPrincipal(User user) {
		this.userId = user.getId();
		this.email = user.getEmail();
		this.password = user.getPassword();
		this.role = user.getRole();
		this.studentId = user.getStudent() == null ? null : user.getStudent().getId();
	}

	public Long getUserId() {
		return userId;
	}

	public Long getStudentId() {
		return studentId;
	}

	public Role getRole() {
		return role;
	}

	public boolean isAdmin() {
		return role == Role.ADMIN;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
	}

	@Override
	public String getPassword() {
		return password;
	}

	@Override
	public String getUsername() {
		return email;
	}
}
