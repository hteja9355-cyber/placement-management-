package com.campus.placement.dto;

public class AuthResponseDTO {

	private final String token;

	private final String tokenType;

	private final long expiresIn;

	private final UserResponseDTO user;

	public AuthResponseDTO(String token, long expiresIn, UserResponseDTO user) {
		this.token = token;
		this.tokenType = "Bearer";
		this.expiresIn = expiresIn;
		this.user = user;
	}

	public String getToken() {
		return token;
	}

	public String getTokenType() {
		return tokenType;
	}

	public long getExpiresIn() {
		return expiresIn;
	}

	public UserResponseDTO getUser() {
		return user;
	}
}
