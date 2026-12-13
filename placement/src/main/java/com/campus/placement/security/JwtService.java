package com.campus.placement.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

@Service
public class JwtService {

	private static final String ISSUER = "campus-placement";

	private final JwtEncoder jwtEncoder;

	private final JwtDecoder jwtDecoder;

	private final Duration tokenLifetime;

	public JwtService(@Value("${app.security.jwt-secret}") String secret,
			@Value("${app.security.jwt-expiration:PT15M}") Duration tokenLifetime) {
		byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
		if (secretBytes.length < 32) {
			throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes.");
		}
		if (tokenLifetime.isZero() || tokenLifetime.isNegative()) {
			throw new IllegalStateException("JWT expiration must be a positive duration.");
		}

		SecretKey secretKey = new SecretKeySpec(secretBytes, "HmacSHA256");
		this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
		this.jwtDecoder = NimbusJwtDecoder.withSecretKey(secretKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();
		this.tokenLifetime = tokenLifetime;
	}

	public String generateToken(CampusUserPrincipal principal) {
		Instant issuedAt = Instant.now();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.issuer(ISSUER)
				.issuedAt(issuedAt)
				.expiresAt(issuedAt.plus(tokenLifetime))
				.subject(principal.getUsername())
				.claim("userId", principal.getUserId())
				.claim("role", principal.getRole().name());
		if (principal.getStudentId() != null) {
			claims.claim("studentId", principal.getStudentId());
		}

		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
	}

	public Jwt decodeToken(String token) {
		return jwtDecoder.decode(token);
	}

	public long getTokenLifetimeSeconds() {
		return tokenLifetime.toSeconds();
	}
}
