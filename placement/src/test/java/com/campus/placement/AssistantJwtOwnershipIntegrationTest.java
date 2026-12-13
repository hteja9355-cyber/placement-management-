package com.campus.placement;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.dto.RagMessageDTO;
import com.campus.placement.entity.Role;
import com.campus.placement.entity.User;
import com.campus.placement.repository.ConversationOwnershipRepository;
import com.campus.placement.repository.UserRepository;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.security.JwtService;
import com.campus.placement.service.RagClientService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "app.security.jwt-secret=Phase5-Comprehensive-Integration-Test-Key")
@AutoConfigureMockMvc
@Transactional
class AssistantJwtOwnershipIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ConversationOwnershipRepository ownershipRepository;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private RagClientService ragClientService;

	@Test
	void jwtAuthenticationAndPersistentOwnershipProtectAssistantConversations() throws Exception {
		User owner = createUser(Role.STUDENT);
		User otherStudent = createUser(Role.STUDENT);
		User admin = createUser(Role.ADMIN);
		String ownerToken = tokenFor(owner);
		String otherStudentToken = tokenFor(otherStudent);
		String adminToken = tokenFor(admin);
		String conversationId = UUID.randomUUID().toString().replace("-", "");
		OffsetDateTime now = OffsetDateTime.now();

		mockMvc.perform(post("/api/v1/assistant/ask")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"What is the package?\",\"companyId\":\"company-101\"}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/assistant/ask")
						.header("Authorization", "Bearer invalid-token")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"What is the package?\",\"companyId\":\"company-101\"}"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/v1/assistant/conversations")
						.header("Authorization", bearer(adminToken)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/assistant/conversations/" + conversationId + "/history")
						.header("Authorization", bearer(adminToken)))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/v1/assistant/conversations/" + conversationId)
						.header("Authorization", bearer(adminToken)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/assistant/ask")
						.header("Authorization", bearer(adminToken))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"What is the package?\",\"companyId\":\"company-101\"}"))
				.andExpect(status().isForbidden());
		verifyNoInteractions(ragClientService);

		when(ragClientService.createConversation())
				.thenReturn(new RagConversationDTO(conversationId, now, now));
		when(ragClientService.getConversationHistory(conversationId))
				.thenReturn(new RagConversationHistoryDTO(conversationId, now, now,
						List.of(new RagMessageDTO("user", "What is the minimum CGPA?", now))));
		when(ragClientService.askQuestion("What about its package?", "company-101", conversationId))
				.thenReturn(new RagAskResponseDTO("See the company documents.", conversationId));

		mockMvc.perform(post("/api/v1/assistant/conversations")
						.header("Authorization", bearer(ownerToken)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.conversation_id").value(conversationId));
		org.junit.jupiter.api.Assertions.assertTrue(
				ownershipRepository.existsByConversationIdAndOwner_Id(conversationId, owner.getId()));

		mockMvc.perform(get("/api/v1/assistant/conversations/" + conversationId + "/history")
						.header("Authorization", bearer(ownerToken)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].content").value("What is the minimum CGPA?"));
		mockMvc.perform(post("/api/v1/assistant/ask")
						.header("Authorization", bearer(ownerToken))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"What about its package?\","
								+ "\"companyId\":\"company-101\","
								+ "\"conversationId\":\"" + conversationId + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value("See the company documents."));

		clearInvocations(ragClientService);
		mockMvc.perform(get("/api/v1/assistant/conversations/" + conversationId + "/history")
						.header("Authorization", bearer(otherStudentToken)))
				.andExpect(status().isNotFound());
		mockMvc.perform(post("/api/v1/assistant/ask")
						.header("Authorization", bearer(otherStudentToken))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"What about its package?\","
								+ "\"companyId\":\"company-101\","
								+ "\"conversationId\":\"" + conversationId + "\"}"))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/v1/assistant/conversations/" + conversationId)
						.header("Authorization", bearer(otherStudentToken)))
				.andExpect(status().isNotFound());
		verifyNoInteractions(ragClientService);
		org.junit.jupiter.api.Assertions.assertTrue(
				ownershipRepository.existsByConversationIdAndOwner_Id(conversationId, owner.getId()));

		mockMvc.perform(delete("/api/v1/assistant/conversations/" + conversationId)
						.header("Authorization", bearer(ownerToken)))
				.andExpect(status().isNoContent());
		org.junit.jupiter.api.Assertions.assertFalse(ownershipRepository.existsByConversationId(conversationId));
		verify(ragClientService).deleteConversation(conversationId);
	}

	private User createUser(Role role) {
		User user = new User();
		user.setEmail(UUID.randomUUID() + "@integration.test");
		user.setPassword("test-only-password-hash");
		user.setRole(role);
		return userRepository.saveAndFlush(user);
	}

	private String tokenFor(User user) {
		return jwtService.generateToken(new CampusUserPrincipal(user));
	}

	private String bearer(String token) {
		return "Bearer " + token;
	}
}
