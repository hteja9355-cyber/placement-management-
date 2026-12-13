package com.campus.placement.config;

import java.util.List;

import com.campus.placement.security.CampusUserDetailsService;
import com.campus.placement.security.JwtAuthenticationFilter;
import com.campus.placement.security.JwtService;
import com.campus.placement.security.RestAccessDeniedHandler;
import com.campus.placement.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public AuthenticationManager authenticationManager(CampusUserDetailsService userDetailsService,
			PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider authenticationProvider = new DaoAuthenticationProvider(userDetailsService);
		authenticationProvider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(List.of(authenticationProvider));
	}

	@Bean
	public JwtAuthenticationFilter jwtAuthenticationFilter(JwtService jwtService,
			CampusUserDetailsService userDetailsService, RestAuthenticationEntryPoint authenticationEntryPoint) {
		return new JwtAuthenticationFilter(jwtService, userDetailsService, authenticationEntryPoint);
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter,
			RestAuthenticationEntryPoint authenticationEntryPoint,
			RestAccessDeniedHandler accessDeniedHandler) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(authenticationEntryPoint)
						.accessDeniedHandler(accessDeniedHandler))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
						.requestMatchers("/api/v1/hello").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/placement-drives/**")
								.hasAnyRole("ADMIN", "STUDENT")
						.requestMatchers("/api/v1/placement-drives/**").hasRole("ADMIN")
						.requestMatchers("/api/v1/company-documents/**").hasRole("ADMIN")
						.requestMatchers("/api/v1/companies/**").hasRole("ADMIN")
						.requestMatchers("/api/v1/assistant/**").hasRole("STUDENT")
						.requestMatchers(HttpMethod.GET, "/api/v1/students/me").hasRole("STUDENT")
						.requestMatchers("/api/v1/students/**").hasRole("ADMIN")
						.requestMatchers(HttpMethod.POST, "/api/v1/applications")
								.hasAnyRole("ADMIN", "STUDENT")
						.requestMatchers(HttpMethod.GET, "/api/v1/applications/mine").hasRole("STUDENT")
						.requestMatchers(HttpMethod.GET, "/api/v1/applications/student/*")
								.hasAnyRole("ADMIN", "STUDENT")
						.requestMatchers(HttpMethod.GET, "/api/v1/applications/drive/*").hasRole("ADMIN")
						.requestMatchers(HttpMethod.GET, "/api/v1/applications")
								.hasRole("ADMIN")
						.requestMatchers(HttpMethod.GET, "/api/v1/applications/*")
								.hasAnyRole("ADMIN", "STUDENT")
						.requestMatchers(HttpMethod.PATCH, "/api/v1/applications/*/status").hasRole("ADMIN")
						.requestMatchers(HttpMethod.DELETE, "/api/v1/applications/*").hasRole("ADMIN")
						.anyRequest().denyAll())
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}
}
