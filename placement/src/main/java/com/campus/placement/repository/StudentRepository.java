package com.campus.placement.repository;

import com.campus.placement.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentRepository extends JpaRepository<Student, Long> {
	boolean existsByEmail(String email);

	boolean existsByEmailAndIdNot(String email, Long id);

	boolean existsByRollNumber(String rollNumber);

	boolean existsByRollNumberAndIdNot(String rollNumber, Long id);
}