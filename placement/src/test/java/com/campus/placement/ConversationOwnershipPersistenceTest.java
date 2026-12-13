package com.campus.placement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import com.campus.placement.entity.ConversationOwnership;
import com.campus.placement.entity.Role;
import com.campus.placement.entity.Student;
import com.campus.placement.entity.User;
import com.campus.placement.repository.ConversationOwnershipRepository;
import com.campus.placement.repository.StudentRepository;
import com.campus.placement.repository.UserRepository;
import com.campus.placement.service.ConversationOwnershipService;
import com.campus.placement.service.StudentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.security.jwt-secret=Conversation-Ownership-Test-Secret-Only-Not-For-Prod")
class ConversationOwnershipPersistenceTest {

	@Autowired
	private ConversationOwnershipRepository ownershipRepository;

	@Autowired
	private ConversationOwnershipService ownershipService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private StudentRepository studentRepository;

	@Autowired
	private StudentService studentService;

	@Test
	void ownershipPersistsAndQueriesByConversationAndUser() {
		User owner = saveUser(null);
		User other = saveUser(null);
		String conversationId = UUID.randomUUID().toString().replace("-", "");

		ownershipService.createOwnership(conversationId, owner.getId());

		ConversationOwnership ownership = ownershipRepository
				.findByConversationIdAndOwner_Id(conversationId, owner.getId())
				.orElseThrow();
		assertNotNull(ownership.getId());
		assertNotNull(ownership.getCreatedAt());
		assertEquals(owner.getId(), ownership.getOwner().getId());
		assertTrue(ownershipRepository.existsByConversationIdAndOwner_Id(conversationId, owner.getId()));
		assertFalse(ownershipRepository.existsByConversationIdAndOwner_Id(conversationId, other.getId()));

		ownershipService.deleteOwnership(conversationId, owner.getId());

		assertFalse(ownershipRepository.existsByConversationId(conversationId));
	}

	@Test
	void deletingStudentAccountCascadesOnlyItsOwnershipRows() {
		Student student = new Student();
		student.setEmail(uniqueEmail());
		student.setRollNumber(UUID.randomUUID().toString());
		student = studentRepository.saveAndFlush(student);
		User owner = saveUser(student);
		String conversationId = UUID.randomUUID().toString().replace("-", "");
		ownershipService.createOwnership(conversationId, owner.getId());

		studentService.deleteStudent(student.getId());

		assertFalse(ownershipRepository.existsByConversationId(conversationId));
	}

	private User saveUser(Student student) {
		User user = new User();
		user.setEmail(uniqueEmail());
		user.setPassword("test-password-hash");
		user.setRole(Role.STUDENT);
		user.setStudent(student);
		return userRepository.saveAndFlush(user);
	}

	private static String uniqueEmail() {
		return UUID.randomUUID() + "@ownership-test.example";
	}

}
