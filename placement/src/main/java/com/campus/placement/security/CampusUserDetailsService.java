package com.campus.placement.security;

import java.util.Locale;

import com.campus.placement.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CampusUserDetailsService implements UserDetailsService {

	private final UserRepository userRepository;

	public CampusUserDetailsService(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@Override
	public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
		String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
		return userRepository.findByEmailIgnoreCase(normalizedEmail)
				.map(CampusUserPrincipal::new)
				.orElseThrow(() -> new UsernameNotFoundException("User not found."));
	}
}
