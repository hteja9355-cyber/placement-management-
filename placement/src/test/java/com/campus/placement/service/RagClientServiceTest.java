package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;

import com.campus.placement.config.RagClientProperties;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.dto.RagIndexResponseDTO;
import com.campus.placement.exception.RagClientException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class RagClientServiceTest {

	private static final String BASE_URL = "http://localhost:8000";

	private static final String TEST_API_KEY = "test-rag-internal-key";

	private RagClientProperties properties;

	private MockRestServiceServer server;

	private RagClientService ragClientService;

	@BeforeEach
	void setUp() {
		properties = new RagClientProperties();
		properties.setBaseUrl(BASE_URL);
		properties.setInternalApiKey(TEST_API_KEY);
		properties.setConnectTimeout(Duration.ofSeconds(2));
		properties.setReadTimeout(Duration.ofSeconds(5));

		RestClient.Builder builder = RestClient.builder()
				.baseUrl(BASE_URL)
				.defaultHeader("X-Internal-API-Key", TEST_API_KEY);
		server = MockRestServiceServer.bindTo(builder).build();
		ragClientService = new RagClientService(builder.build(), properties);
	}

	@AfterEach
	void verifyRequests() {
		server.verify();
	}

	@Test
	void indexDocumentPostsPdfAsMultipartWithInternalKey() {
		server.expect(requestTo(BASE_URL + "/documents/index"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("company-101")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("policy.pdf")))
				.andRespond(withSuccess(
						"{\"company_id\":\"company-101\",\"chunk_count\":2}",
						MediaType.APPLICATION_JSON));

		RagIndexResponseDTO response = ragClientService.indexDocument(
				"company-101",
				"policy.pdf",
				"%PDF-1.7 policy".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

		assertEquals("company-101", response.companyId());
		assertEquals(2, response.chunkCount());
	}

	@Test
	void indexDocumentIncludesSourceDocumentIdForRetrySafety() {
		server.expect(requestTo(BASE_URL + "/documents/index"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("source_document_id")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("42")))
				.andRespond(withSuccess(
						"{\"company_id\":\"company-101\",\"chunk_count\":1}",
						MediaType.APPLICATION_JSON));

		RagIndexResponseDTO response = ragClientService.indexDocument(
				"company-101",
				"42",
				"policy.pdf",
				"%PDF-1.7 policy".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

		assertEquals("company-101", response.companyId());
	}

	@Test
	void deleteIndexedDocumentUsesAuthenticatedDeletionEndpoint() {
		server.expect(requestTo(BASE_URL + "/documents/42/index"))
				.andExpect(method(HttpMethod.DELETE))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andRespond(withNoContent());

		ragClientService.deleteIndexedDocument(42L);
	}

	@Test
	void askQuestionSendsExpectedJsonAndInternalKey() {
		server.expect(requestTo(BASE_URL + "/ask"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(content().json(
						"{\"question\":\"What about its package?\",\"company_id\":\"company-101\","
								+ "\"conversation_id\":\"0123456789abcdef0123456789abcdef\"}"))
				.andRespond(withSuccess(
						"{\"answer\":\"See the retrieved policy.\","
								+ "\"conversation_id\":\"0123456789abcdef0123456789abcdef\"}",
						MediaType.APPLICATION_JSON));

		RagAskResponseDTO response = ragClientService.askQuestion(
				"What about its package?",
				"company-101",
				"0123456789abcdef0123456789abcdef");

		assertEquals("See the retrieved policy.", response.answer());
		assertEquals("0123456789abcdef0123456789abcdef", response.conversationId());
	}

	@Test
	void conversationMethodsSendInternalKeyAndMapResponses() {
		server.expect(requestTo(BASE_URL + "/conversations"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andRespond(withSuccess(
						"{\"conversation_id\":\"0123456789abcdef0123456789abcdef\","
								+ "\"created_at\":\"2026-12-12T10:00:00+00:00\","
								+ "\"updated_at\":\"2026-12-12T10:00:00+00:00\"}",
						MediaType.APPLICATION_JSON));
		server.expect(requestTo(
				BASE_URL + "/conversations/0123456789abcdef0123456789abcdef/history"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andRespond(withSuccess(
						"{\"conversation_id\":\"0123456789abcdef0123456789abcdef\","
								+ "\"created_at\":\"2026-12-12T10:00:00+00:00\","
								+ "\"updated_at\":\"2026-12-12T10:01:00+00:00\","
								+ "\"messages\":[{\"role\":\"user\",\"content\":\"Hello\","
								+ "\"timestamp\":\"2026-12-12T10:00:30+00:00\"}]}",
						MediaType.APPLICATION_JSON));
		server.expect(requestTo(
				BASE_URL + "/conversations/0123456789abcdef0123456789abcdef"))
				.andExpect(method(HttpMethod.DELETE))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andRespond(withNoContent());

		var conversation = ragClientService.createConversation();
		RagConversationHistoryDTO history = ragClientService.getConversationHistory(
				"0123456789abcdef0123456789abcdef");
		ragClientService.deleteConversation("0123456789abcdef0123456789abcdef");

		assertEquals("0123456789abcdef0123456789abcdef", conversation.conversationId());
		assertEquals(1, history.messages().size());
		assertEquals("Hello", history.messages().get(0).content());
	}

	@Test
	void unsuccessfulResponsesDoNotExposeResponseBody() {
		server.expect(requestTo(BASE_URL + "/conversations"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-API-Key", TEST_API_KEY))
				.andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
						.contentType(MediaType.TEXT_PLAIN)
						.body("sensitive provider response"));

		RagClientException exception = assertThrows(
				RagClientException.class,
				() -> ragClientService.createConversation());

		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());
		assertFalse(exception.getMessage().contains("sensitive provider response"));
		assertFalse(exception.getMessage().contains(TEST_API_KEY));
	}

	@Test
	void timeoutsAndConnectionFailuresReturnSafeErrors() throws IOException {
		server.expect(requestTo(BASE_URL + "/conversations"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withException(new SocketTimeoutException("sensitive timeout details")));

		RagClientException exception = assertThrows(
				RagClientException.class,
				() -> ragClientService.createConversation());

		assertEquals(HttpStatus.GATEWAY_TIMEOUT, exception.getStatusCode());
		assertEquals("RAG service request timed out.", exception.getMessage());
		assertFalse(exception.getMessage().contains(TEST_API_KEY));
	}

	@Test
	void connectionFailuresReturnServiceUnavailable() throws IOException {
		server.expect(requestTo(BASE_URL + "/conversations"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withException(new ConnectException("sensitive connection details")));

		RagClientException exception = assertThrows(
				RagClientException.class,
				() -> ragClientService.createConversation());

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		assertEquals("RAG service is unavailable.", exception.getMessage());
		assertFalse(exception.getMessage().contains(TEST_API_KEY));
	}

	@Test
	void missingInternalKeyFailsWithoutSendingARequest() {
		properties.setInternalApiKey("");

		RagClientException exception = assertThrows(
				RagClientException.class,
				() -> ragClientService.createConversation());

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
		assertFalse(exception.getMessage().contains(TEST_API_KEY));
	}
}
