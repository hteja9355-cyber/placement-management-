package com.campus.placement.service;

import com.campus.placement.entity.OutboxEvent;

public record OutboxEventTask(
		Long eventId,
		Long documentId,
		String companyId,
		int attemptCount,
		OutboxEvent.EventType eventType) {
}
