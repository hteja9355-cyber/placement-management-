package com.campus.placement.repository;

import java.util.Optional;

import com.campus.placement.entity.ConversationOwnership;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationOwnershipRepository extends JpaRepository<ConversationOwnership, Long> {

	Optional<ConversationOwnership> findByConversationIdAndOwner_Id(String conversationId, Long ownerId);

	boolean existsByConversationIdAndOwner_Id(String conversationId, Long ownerId);

	boolean existsByConversationId(String conversationId);

	long deleteByConversationIdAndOwner_Id(String conversationId, Long ownerId);
}
