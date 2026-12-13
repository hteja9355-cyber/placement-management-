package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import com.campus.placement.dto.StudentRegistrationRequest;
import com.campus.placement.entity.Student;
import com.campus.placement.entity.User;
import com.campus.placement.exception.StudentAlreadyExistsException;
import com.campus.placement.exception.StudentNotFoundException;
import com.campus.placement.repository.StudentRepository;
import com.campus.placement.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudentServiceTest {

	@Mock
	private StudentRepository studentRepository;

	@Mock
	private UserRepository userRepository;

	@InjectMocks
	private StudentService studentService;

	@Test
	void updateStudentSavesUpdatedDetailsWhenUnique() {
		Long id = 1L;
		Student student = new Student();
		student.setId(id);
		StudentRegistrationRequest request = request("new@example.com", "ROLL-2");
		when(studentRepository.findById(id)).thenReturn(Optional.of(student));
		when(studentRepository.save(student)).thenReturn(student);

		Student updatedStudent = studentService.updateStudent(id, request);

		assertSame(student, updatedStudent);
		assertEquals("Test Student", student.getFullName());
		assertEquals("new@example.com", student.getEmail());
		assertEquals("ROLL-2", student.getRollNumber());
		assertEquals("Computer Science", student.getDepartment());
		assertEquals(new BigDecimal("8.00"), student.getCgpa());
		assertEquals(2026, student.getGraduationYear());
		verify(studentRepository).existsByEmailAndIdNot("new@example.com", id);
		verify(studentRepository).existsByRollNumberAndIdNot("ROLL-2", id);
		verify(studentRepository).save(student);
	}

	@Test
	void updateStudentSynchronizesLinkedAccountEmail() {
		Long id = 1L;
		Student student = new Student();
		student.setId(id);
		User user = new User();
		user.setId(5L);
		user.setStudent(student);
		StudentRegistrationRequest request = request("new@example.com", "ROLL-2");
		when(studentRepository.findById(id)).thenReturn(Optional.of(student));
		when(userRepository.findByStudentId(id)).thenReturn(Optional.of(user));
		when(studentRepository.save(student)).thenReturn(student);

		studentService.updateStudent(id, request);

		assertEquals("new@example.com", user.getEmail());
		verify(userRepository).save(user);
	}

	@Test
	void updateStudentRejectsEmailUsedByAnotherStudent() {
		Long id = 1L;
		when(studentRepository.findById(id)).thenReturn(Optional.of(new Student()));
		when(studentRepository.existsByEmailAndIdNot("used@example.com", id)).thenReturn(true);

		assertThrows(StudentAlreadyExistsException.class,
				() -> studentService.updateStudent(id, request("used@example.com", "ROLL-2")));
		verify(studentRepository, never()).save(org.mockito.ArgumentMatchers.any(Student.class));
	}

	@Test
	void updateStudentRejectsRollNumberUsedByAnotherStudent() {
		Long id = 1L;
		when(studentRepository.findById(id)).thenReturn(Optional.of(new Student()));
		when(studentRepository.existsByEmailAndIdNot("new@example.com", id)).thenReturn(false);
		when(studentRepository.existsByRollNumberAndIdNot("used-roll", id)).thenReturn(true);

		assertThrows(StudentAlreadyExistsException.class,
				() -> studentService.updateStudent(id, request("new@example.com", "used-roll")));
		verify(studentRepository, never()).save(org.mockito.ArgumentMatchers.any(Student.class));
	}

	@Test
	void deleteStudentDeletesExistingStudent() {
		Long id = 1L;
		Student student = new Student();
		when(studentRepository.findById(id)).thenReturn(Optional.of(student));

		studentService.deleteStudent(id);

		verify(studentRepository).delete(student);
		verify(userRepository).deleteByStudentId(id);
	}

	@Test
	void deleteStudentRejectsMissingStudent() {
		Long id = 1L;
		when(studentRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(StudentNotFoundException.class, () -> studentService.deleteStudent(id));
		verify(studentRepository, never()).delete(org.mockito.ArgumentMatchers.any(Student.class));
	}

	private StudentRegistrationRequest request(String email, String rollNumber) {
		StudentRegistrationRequest request = new StudentRegistrationRequest();
		request.setFullName("Test Student");
		request.setEmail(email);
		request.setRollNumber(rollNumber);
		request.setDepartment("Computer Science");
		request.setCgpa(new BigDecimal("8.00"));
		request.setGraduationYear(2026);
		return request;
	}
}
