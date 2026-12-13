package com.campus.placement;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;

import com.campus.placement.dto.RagConversationDTO;
import com.campus.placement.dto.RagConversationHistoryDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.entity.PlacementApplication;
import com.campus.placement.entity.PlacementDrive;
import com.campus.placement.entity.Role;
import com.campus.placement.entity.Student;
import com.campus.placement.entity.User;
import com.campus.placement.dto.RagAskResponseDTO;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.PlacementApplicationRepository;
import com.campus.placement.repository.PlacementDriveRepository;
import com.campus.placement.repository.StudentRepository;
import com.campus.placement.repository.UserRepository;
import com.campus.placement.security.CampusUserPrincipal;
import com.campus.placement.service.ConversationOwnershipService;
import com.campus.placement.service.RagClientService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = "app.security.jwt-secret=CampusPlacement-Test-Key-Only-Not-For-Prod-2026")
@AutoConfigureMockMvc
@Transactional
class SecurityIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private StudentRepository studentRepository;

	@Autowired
	private CompanyRepository companyRepository;

	@Autowired
	private PlacementDriveRepository placementDriveRepository;

	@Autowired
	private PlacementApplicationRepository placementApplicationRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@MockitoBean
	private RagClientService ragClientService;

	@MockitoBean
	private ConversationOwnershipService conversationOwnershipService;

	@Test
	void unauthenticatedRequestToProtectedEndpointReturnsUnauthorized() throws Exception {
		mockMvc.perform(get("/api/v1/companies"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/placement-drives")
						.header("Authorization", "Bearer not-a-valid-token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void assistantEndpointsRequireAnAuthenticatedStudent() throws Exception {
		mockMvc.perform(post("/api/v1/assistant/ask")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What is the package?","companyId":"company-101"}
								"""))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(1L, Role.ADMIN)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What is the package?","companyId":"company-101"}
								"""))
				.andExpect(status().isForbidden());

		verifyNoInteractions(ragClientService);
	}

	@Test
	void studentCanAskAStandaloneQuestionThroughTheAssistantApi() throws Exception {
		when(ragClientService.askQuestion(
				"What is the package?", "company-101", null))
				.thenReturn(new RagAskResponseDTO("The retrieved documents do not specify this.", null));

		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(42L, Role.STUDENT)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What is the package?","companyId":"company-101",
								"studentId":999,"userId":999}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value("The retrieved documents do not specify this."));

		verify(ragClientService).askQuestion("What is the package?", "company-101", null);
	}

	@Test
	void assistantAskValidatesQuestionAndConversationId() throws Exception {
		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(42L, Role.STUDENT)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":" ","companyId":"company-101"}
								"""))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(42L, Role.STUDENT)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What is the package?","companyId":"company-101","conversationId":"invalid"}
								"""))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(ragClientService);
	}

	@Test
	void studentCreatesConversationAndOwnershipUsesAuthenticatedPrincipal() throws Exception {
		String conversationId = "0123456789abcdef0123456789abcdef";
		OffsetDateTime now = OffsetDateTime.now();
		when(ragClientService.createConversation())
				.thenReturn(new RagConversationDTO(conversationId, now, now));

		mockMvc.perform(post("/api/v1/assistant/conversations")
						.with(user(principal(42L, Role.STUDENT))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.conversation_id").value(conversationId));

		verify(conversationOwnershipService).createOwnership(conversationId, 42L);
	}

	@Test
	void ownerCanAskReadAndDeleteTheirConversation() throws Exception {
		String conversationId = "0123456789abcdef0123456789abcdef";
		OffsetDateTime now = OffsetDateTime.now();
		when(conversationOwnershipService.isOwnedBy(conversationId, 42L)).thenReturn(true);
		when(ragClientService.getConversationHistory(conversationId))
				.thenReturn(new RagConversationHistoryDTO(conversationId, now, now, List.of()));
		when(ragClientService.askQuestion("What about its package?", "company-101", conversationId))
				.thenReturn(new RagAskResponseDTO("See the company documents.", conversationId));

		mockMvc.perform(get("/api/v1/assistant/conversations/" + conversationId + "/history")
						.with(user(principal(42L, Role.STUDENT))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.conversation_id").value(conversationId));

		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(42L, Role.STUDENT)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What about its package?","companyId":"company-101",
								"conversationId":"0123456789abcdef0123456789abcdef"}
								"""))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/v1/assistant/conversations/" + conversationId)
						.with(user(principal(42L, Role.STUDENT))))
				.andExpect(status().isNoContent());

		verify(ragClientService).getConversationHistory(conversationId);
		verify(ragClientService).askQuestion("What about its package?", "company-101", conversationId);
		verify(ragClientService).deleteConversation(conversationId);
		verify(conversationOwnershipService).deleteOwnership(conversationId, 42L);
	}

	@Test
	void differentStudentCannotReadAskWithOrDeleteConversation() throws Exception {
		String conversationId = "0123456789abcdef0123456789abcdef";
		when(conversationOwnershipService.isOwnedBy(conversationId, 99L)).thenReturn(false);

		mockMvc.perform(get("/api/v1/assistant/conversations/" + conversationId + "/history")
						.with(user(principal(99L, Role.STUDENT))))
				.andExpect(status().isNotFound());

		mockMvc.perform(delete("/api/v1/assistant/conversations/" + conversationId)
						.with(user(principal(99L, Role.STUDENT))))
				.andExpect(status().isNotFound());

		mockMvc.perform(post("/api/v1/assistant/ask")
						.with(user(principal(99L, Role.STUDENT)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"What about its package?","companyId":"company-101",
								"conversationId":"0123456789abcdef0123456789abcdef"}
								"""))
				.andExpect(status().isNotFound());

		verifyNoInteractions(ragClientService);
	}

	@Test
	void studentCanViewDrivesButCannotManageStudents() throws Exception {
		mockMvc.perform(get("/api/v1/placement-drives")
						.with(user("student").roles("STUDENT")))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/students")
						.with(user("student").roles("STUDENT")))
				.andExpect(status().isForbidden());
	}

	@Test
	void adminCanViewCompanyAndStudentRecords() throws Exception {
		mockMvc.perform(get("/api/v1/companies")
						.with(user("admin").roles("ADMIN")))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/students")
						.with(user("admin").roles("ADMIN")))
				.andExpect(status().isOk());
	}

	@Test
	void companyDocumentEndpointsAreRestrictedToAdmins() throws Exception {
		MockMultipartFile file = new MockMultipartFile("file", "policy.pdf", "application/pdf",
				"%PDF-1.7 test".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

		mockMvc.perform(get("/api/v1/company-documents")
						.with(user("student").roles("STUDENT")))
				.andExpect(status().isForbidden());
		mockMvc.perform(multipart("/api/v1/company-documents/upload")
						.file(file)
						.param("companyId", "1")
						.with(user("student").roles("STUDENT")))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/v1/company-documents/1")
						.with(user("student").roles("STUDENT")))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/api/v1/company-documents")
						.with(user("admin").roles("ADMIN")))
				.andExpect(status().isOk());
		mockMvc.perform(multipart("/api/v1/company-documents/upload")
						.file(file)
						.param("companyId", "999")
						.with(user("admin").roles("ADMIN")))
				.andExpect(status().isNotFound());
	}

	@Test
	void registrationLoginAndOwnershipAreEnforced() throws Exception {
		Student student = saveStudent("own@example.com", "OWN-1");
		Student otherStudent = saveStudent("other@example.com", "OTHER-1");
		PlacementDrive drive = saveDrive();
		PlacementApplication ownApplication = saveApplication(student, drive);
		PlacementApplication otherApplication = saveApplication(otherStudent, drive);

		String registration = """
				{"studentId":%d,"email":"own@example.com","rollNumber":"OWN-1",
				"password":"student-password-123","role":"ADMIN"}
				""".formatted(student.getId());
		mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registration))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value("STUDENT"))
				.andExpect(jsonPath("$.password").doesNotExist());
		String storedPassword = userRepository.findByEmailIgnoreCase("own@example.com")
				.orElseThrow().getPassword();
		assertTrue(storedPassword.startsWith("$2"));
		assertTrue(passwordEncoder.matches("student-password-123", storedPassword));
		mockMvc.perform(post("/api/v1/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registration))
				.andExpect(status().isConflict());

		String login = """
				{"email":"own@example.com","password":"student-password-123"}
				""";
		MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(login))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.user.studentId").value(student.getId()))
				.andReturn();
		String token = JsonPath.read(loginResult.getResponse().getContentAsString(), "$.token");

		mockMvc.perform(get("/api/v1/students/me")
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(student.getId()));

		mockMvc.perform(get("/api/v1/applications/mine")
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/applications/" + ownApplication.getId())
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/applications/" + otherApplication.getId())
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/applications/student/" + otherStudent.getId())
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/applications/drive/" + drive.getId())
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/applications")
						.header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/applications")
						.header("Authorization", "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"studentId":%d,"placementDriveId":%d}
								""".formatted(otherStudent.getId(), drive.getId())))
				.andExpect(status().isForbidden());
	}

	@Test
	void loginRejectsInvalidCredentials() throws Exception {
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"missing@example.com","password":"wrong-password"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value(containsString("Invalid email or password")));
	}

	private Student saveStudent(String email, String rollNumber) {
		Student student = new Student();
		student.setFullName("Test Student");
		student.setEmail(email);
		student.setRollNumber(rollNumber);
		student.setDepartment("Computer Science");
		student.setGraduationYear(2027);
		student.setCgpa(new java.math.BigDecimal("8.0"));
		return studentRepository.saveAndFlush(student);
	}

	private CampusUserPrincipal principal(Long userId, Role role) {
		User user = new User();
		user.setId(userId);
		user.setEmail(role.name().toLowerCase() + userId + "@example.com");
		user.setPassword("not-used-by-mock-auth");
		user.setRole(role);
		return new CampusUserPrincipal(user);
	}

	private PlacementDrive saveDrive() {
		Company company = new Company();
		company.setCompanyName("Test Company");
		company = companyRepository.saveAndFlush(company);

		PlacementDrive drive = new PlacementDrive();
		drive.setCompany(company);
		drive.setJobRole("Engineer");
		drive.setMinimumCgpa(new java.math.BigDecimal("7.0"));
		drive.setEligibleDepartments("Computer Science");
		drive.setGraduationYear(2027);
		return placementDriveRepository.saveAndFlush(drive);
	}

	private PlacementApplication saveApplication(Student student, PlacementDrive drive) {
		PlacementApplication application = new PlacementApplication();
		application.setStudent(student);
		application.setPlacementDrive(drive);
		application.setApplicationDate(java.time.LocalDate.now());
		application.setStatus("APPLIED");
		return placementApplicationRepository.saveAndFlush(application);
	}
}
