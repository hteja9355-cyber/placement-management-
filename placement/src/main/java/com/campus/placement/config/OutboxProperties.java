package com.campus.placement.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.outbox")
public class OutboxProperties {

	private boolean enabled = true;

	private Duration pollInterval = Duration.ofSeconds(5);

	private Duration initialBackoff = Duration.ofSeconds(5);

	private Duration maximumBackoff = Duration.ofMinutes(5);

	private Duration processingTimeout = Duration.ofMinutes(2);

	private int maximumAttempts = 5;

	private int batchSize = 25;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Duration getPollInterval() {
		return pollInterval;
	}

	public void setPollInterval(Duration pollInterval) {
		this.pollInterval = requirePositive(pollInterval, "pollInterval");
	}

	public Duration getInitialBackoff() {
		return initialBackoff;
	}

	public void setInitialBackoff(Duration initialBackoff) {
		this.initialBackoff = requirePositive(initialBackoff, "initialBackoff");
	}

	public Duration getMaximumBackoff() {
		return maximumBackoff;
	}

	public void setMaximumBackoff(Duration maximumBackoff) {
		this.maximumBackoff = requirePositive(maximumBackoff, "maximumBackoff");
	}

	public Duration getProcessingTimeout() {
		return processingTimeout;
	}

	public void setProcessingTimeout(Duration processingTimeout) {
		this.processingTimeout = requirePositive(processingTimeout, "processingTimeout");
	}

	public int getMaximumAttempts() {
		return maximumAttempts;
	}

	public void setMaximumAttempts(int maximumAttempts) {
		if (maximumAttempts < 1) {
			throw new IllegalArgumentException("maximumAttempts must be at least one.");
		}
		this.maximumAttempts = maximumAttempts;
	}

	public int getBatchSize() {
		return batchSize;
	}

	public void setBatchSize(int batchSize) {
		if (batchSize < 1) {
			throw new IllegalArgumentException("batchSize must be at least one.");
		}
		this.batchSize = batchSize;
	}

	private static Duration requirePositive(Duration value, String propertyName) {
		if (value == null || value.isZero() || value.isNegative()) {
			throw new IllegalArgumentException(propertyName + " must be positive.");
		}
		return value;
	}
}
