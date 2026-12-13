package com.campus.placement.repository;
import java.util.Optional;
import com.campus.placement.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
public interface UserRepository extends JpaRepository<User, Long> {
	Optional<User> findByEmailIgnoreCase(String email);
	boolean existsByEmailIgnoreCase(String email);
	boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

	boolean existsByStudentId(Long studentId);

	Optional<User> findByStudentId(Long studentId);

	void deleteByStudentId(Long studentId);
}
