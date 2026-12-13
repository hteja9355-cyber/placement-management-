package com.campus.placement.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.campus.placement.dto.PlacementApplicationRequestDTO;
import com.campus.placement.dto.PlacementApplicationStatusUpdateDTO;
import com.campus.placement.entity.PlacementApplication;
import com.campus.placement.entity.PlacementDrive;
import com.campus.placement.entity.Student;
import com.campus.placement.exception.DuplicatePlacementApplicationException;
import com.campus.placement.exception.PlacementApplicationNotFoundException;
import com.campus.placement.exception.PlacementDriveNotFoundException;
import com.campus.placement.exception.StudentNotEligibleException;
import com.campus.placement.exception.StudentNotFoundException;
import com.campus.placement.repository.PlacementApplicationRepository;
import com.campus.placement.repository.PlacementDriveRepository;
import com.campus.placement.repository.StudentRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class PlacementApplicationService {

	private static final String INITIAL_STATUS = "APPLIED";

	private final PlacementApplicationRepository placementApplicationRepository;

	private final StudentRepository studentRepository;

	private final PlacementDriveRepository placementDriveRepository;

	public PlacementApplicationService(PlacementApplicationRepository placementApplicationRepository,
			StudentRepository studentRepository, PlacementDriveRepository placementDriveRepository) {
		this.placementApplicationRepository = placementApplicationRepository;
		this.studentRepository = studentRepository;
		this.placementDriveRepository = placementDriveRepository;
	}

	public PlacementApplication applyForPlacementDrive(PlacementApplicationRequestDTO request) {
		Student student = studentRepository.findById(request.getStudentId())
				.orElseThrow(() -> new StudentNotFoundException(request.getStudentId()));
		PlacementDrive placementDrive = placementDriveRepository.findById(request.getPlacementDriveId())
				.orElseThrow(() -> new PlacementDriveNotFoundException(request.getPlacementDriveId()));

		checkEligibility(student, placementDrive);

		if (placementApplicationRepository.existsByStudentIdAndPlacementDriveId(
				request.getStudentId(), request.getPlacementDriveId())) {
			throw new DuplicatePlacementApplicationException(request.getStudentId(), request.getPlacementDriveId());
		}

		PlacementApplication application = new PlacementApplication();
		application.setStudent(student);
		application.setPlacementDrive(placementDrive);
		application.setApplicationDate(LocalDate.now());
		application.setStatus(INITIAL_STATUS);

		try {
			return placementApplicationRepository.save(application);
		} catch (DataIntegrityViolationException exception) {
			throw new DuplicatePlacementApplicationException(request.getStudentId(), request.getPlacementDriveId());
		}
	}

	public void checkEligibility(Student student, PlacementDrive placementDrive) {
		List<String> reasons = new ArrayList<>();
		BigDecimal minimumCgpa = placementDrive.getMinimumCgpa();

		if (student.getCgpa() == null) {
			reasons.add("Student CGPA is required to check eligibility.");
		} else if (minimumCgpa != null && student.getCgpa().compareTo(minimumCgpa) < 0) {
			reasons.add("Student CGPA must be at least " + minimumCgpa + ".");
		}

		String studentDepartment = student.getDepartment();
		String eligibleDepartments = placementDrive.getEligibleDepartments();
		boolean departmentEligible = studentDepartment != null && eligibleDepartments != null
				&& !eligibleDepartments.isBlank()
				&& Arrays.stream(eligibleDepartments.split(","))
						.map(String::trim)
						.anyMatch(department -> department.equalsIgnoreCase(studentDepartment.trim()));
		if (!departmentEligible) {
			reasons.add("Student department '" + studentDepartment
					+ "' is not included in the placement drive's eligible departments.");
		}

		if (!Objects.equals(student.getGraduationYear(), placementDrive.getGraduationYear())) {
			reasons.add("Student graduation year must match the placement drive's graduation year ("
					+ placementDrive.getGraduationYear() + ").");
		}

		if (!reasons.isEmpty()) {
			throw new StudentNotEligibleException("Student is not eligible: " + String.join(" ", reasons));
		}
	}

	public List<PlacementApplication> getAllApplications() {
		return placementApplicationRepository.findAll();
	}

	public PlacementApplication getApplicationById(Long id) {
		return placementApplicationRepository.findById(id)
				.orElseThrow(() -> new PlacementApplicationNotFoundException(id));
	}

	public List<PlacementApplication> getApplicationsByStudentId(Long studentId) {
		return placementApplicationRepository.findByStudentId(studentId);
	}

	public List<PlacementApplication> getApplicationsByPlacementDriveId(Long placementDriveId) {
		return placementApplicationRepository.findByPlacementDriveId(placementDriveId);
	}

	public PlacementApplication updateApplicationStatus(Long id, PlacementApplicationStatusUpdateDTO request) {
		PlacementApplication application = getApplicationById(id);
		application.setStatus(request.getStatus());
		return placementApplicationRepository.save(application);
	}

	public void deleteApplication(Long id) {
		placementApplicationRepository.delete(getApplicationById(id));
	}
}
