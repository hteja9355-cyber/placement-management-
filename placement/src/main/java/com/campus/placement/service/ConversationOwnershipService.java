package com.campus.placement.service;

import com.campus.placement.entity.ConversationOwnership;
import com.campus.placement.repository.ConversationOwnershipRepository;
import com.campus.placement.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversationOwnershipService {

	private final ConversationOwnershipRepository ownershipRepository;

	private final UserRepository userRepository;

	public ConversationOwnershipService(
			ConversationOwnershipRepository ownershipRepository,
			UserRepository userRepository) {
		this.ownershipRepository = ownershipRepository;
		this.userRepository = userRepository;
	}

	@Transactional
	public void createOwnership(String conversationId, Long authenticatedUserId) {
		ConversationOwnership ownership = new ConversationOwnership();
		ownership.setConversationId(conversationId);
		ownership.setOwner(userRepository.getReferenceById(authenticatedUserId));
		ownershipRepository.saveAndFlush(ownership);
	}

	@Transactional(readOnly = true)
	public boolean isOwnedBy(String conversationId, Long authenticatedUserId) {
		return ownershipRepository.existsByConversationIdAndOwner_Id(conversationId, authenticatedUserId);
	}

	@Transactional(readOnly = true)
	public boolean hasOwnership(String conversationId) {
		return ownershipRepository.existsByConversationId(conversationId);
	}

	@Transactional
	public void deleteOwnership(String conversationId, Long authenticatedUserId) {
		ownershipRepository.deleteByConversationIdAndOwner_Id(conversationId, authenticatedUserId);
	}
}
