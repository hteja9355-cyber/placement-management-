package com.campus.placement.service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campus.placement.dto.StudentRegistrationRequest;
import com.campus.placement.entity.Student;
import com.campus.placement.entity.User;
import com.campus.placement.exception.StudentAlreadyExistsException;
import com.campus.placement.exception.StudentNotFoundException;
import com.campus.placement.repository.StudentRepository;
import com.campus.placement.repository.UserRepository;

@Service
public class StudentService {

	private final StudentRepository studentRepository;

	private final UserRepository userRepository;

	public StudentService(StudentRepository studentRepository, UserRepository userRepository) {
		this.studentRepository = studentRepository;
		this.userRepository = userRepository;
	}

	public Student registerStudent(StudentRegistrationRequest request) {
		if (studentRepository.existsByEmail(request.getEmail())) {
			throw new StudentAlreadyExistsException("A student with this email already exists.");
		}
		if (studentRepository.existsByRollNumber(request.getRollNumber())) {
			throw new StudentAlreadyExistsException("A student with this roll number already exists.");
		}

		Student student = new Student();
		student.setFullName(request.getFullName());
		student.setEmail(request.getEmail());
		student.setRollNumber(request.getRollNumber());
		student.setDepartment(request.getDepartment());
		student.setCgpa(request.getCgpa());
		student.setGraduationYear(request.getGraduationYear());

		try {
			return studentRepository.save(student);
		} catch (DataIntegrityViolationException exception) {
			throw new StudentAlreadyExistsException("A student with this email or roll number already exists.");
		}
	}

	public List<Student> getAllStudents() {
		return studentRepository.findAll();
	}

	public Student getStudentById(Long id) {
		return studentRepository.findById(id)
				.orElseThrow(() -> new StudentNotFoundException(id));
	}

	@Transactional
	public Student updateStudent(Long id, StudentRegistrationRequest request) {
		Student student = getStudentById(id);
		Optional<User> linkedUser = userRepository.findByStudentId(id);
		if (studentRepository.existsByEmailAndIdNot(request.getEmail(), id)) {
			throw new StudentAlreadyExistsException("A student with this email already exists.");
		}
		if (studentRepository.existsByRollNumberAndIdNot(request.getRollNumber(), id)) {
			throw new StudentAlreadyExistsException("A student with this roll number already exists.");
		}
		if (linkedUser.isPresent() && userRepository.existsByEmailIgnoreCaseAndIdNot(
				request.getEmail().trim(), linkedUser.get().getId())) {
			throw new StudentAlreadyExistsException("An account with this email already exists.");
		}

		student.setFullName(request.getFullName());
		student.setEmail(request.getEmail());
		student.setRollNumber(request.getRollNumber());
		student.setDepartment(request.getDepartment());
		if (request.getCgpa() != null) {
			student.setCgpa(request.getCgpa());
		}
		student.setGraduationYear(request.getGraduationYear());
		linkedUser.ifPresent(user -> user.setEmail(request.getEmail().trim().toLowerCase(Locale.ROOT)));

		try {
			Student updatedStudent = studentRepository.save(student);
			linkedUser.ifPresent(userRepository::save);
			return updatedStudent;
		} catch (DataIntegrityViolationException exception) {
			throw new StudentAlreadyExistsException("A student with this email or roll number already exists.");
		}
	}

	@Transactional
	public void deleteStudent(Long id) {
		Student student = getStudentById(id);
		userRepository.deleteByStudentId(id);
		studentRepository.delete(student);
	}
}