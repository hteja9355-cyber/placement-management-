package com.campus.placement.config;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.campus.placement.entity.Role;
import com.campus.placement.entity.User;
import com.campus.placement.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminAccountInitializer implements ApplicationRunner {

	private final UserRepository userRepository;

	private final PasswordEncoder passwordEncoder;

	private final String adminEmail;

	private final String adminPassword;

	public AdminAccountInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder,
			@Value("${app.security.admin.email:}") String adminEmail,
			@Value("${app.security.admin.password:}") String adminPassword) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.adminEmail = adminEmail;
		this.adminPassword = adminPassword;
	}

	@Override
	public void run(ApplicationArguments arguments) {
		if (adminEmail.isBlank() && adminPassword.isBlank()) {
			return;
		}
		if (adminEmail.isBlank() || adminPassword.isBlank()) {
			throw new IllegalStateException("Both ADMIN_EMAIL and ADMIN_PASSWORD must be configured together.");
		}
		int passwordBytes = adminPassword.getBytes(StandardCharsets.UTF_8).length;
		if (adminPassword.length() < 12 || passwordBytes > 72) {
			throw new IllegalStateException(
					"The initial administrator password must be at least 12 characters and no more than 72 UTF-8 bytes.");
		}

		String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
		User existingUser = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
		if (existingUser != null) {
			if (existingUser.getRole() != Role.ADMIN) {
				throw new IllegalStateException("The configured administrator email already belongs to a student.");
			}
			return;
		}

		User admin = new User();
		admin.setEmail(normalizedEmail);
		admin.setPassword(passwordEncoder.encode(adminPassword));
		admin.setRole(Role.ADMIN);
		userRepository.saveAndFlush(admin);
	}
}
