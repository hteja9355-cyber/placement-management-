package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlacementApplicationServiceTest {

	@Mock
	private PlacementApplicationRepository placementApplicationRepository;

	@Mock
	private StudentRepository studentRepository;

	@Mock
	private PlacementDriveRepository placementDriveRepository;

	@InjectMocks
	private PlacementApplicationService placementApplicationService;

	@Test
	void applyForPlacementDriveSetsDateAndInitialStatus() {
		Long studentId = 1L;
		Long driveId = 2L;
		Student student = eligibleStudent();
		PlacementDrive placementDrive = eligiblePlacementDrive();
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(placementDrive));
		when(placementApplicationRepository.save(org.mockito.ArgumentMatchers.any(PlacementApplication.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		PlacementApplication application = placementApplicationService
				.applyForPlacementDrive(request(studentId, driveId));

		assertSame(student, application.getStudent());
		assertSame(placementDrive, application.getPlacementDrive());
		assertEquals(LocalDate.now(), application.getApplicationDate());
		assertEquals("APPLIED", application.getStatus());
	}

	@Test
	void applyForPlacementDriveRejectsStudentBelowMinimumCgpa() {
		Long studentId = 1L;
		Long driveId = 2L;
		Student student = eligibleStudent();
		student.setCgpa(new BigDecimal("7.49"));
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(eligiblePlacementDrive()));

		StudentNotEligibleException exception = assertThrows(StudentNotEligibleException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));

		assertEquals("Student is not eligible: Student CGPA must be at least 7.50.", exception.getMessage());
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsStudentWithoutCgpa() {
		Long studentId = 1L;
		Long driveId = 2L;
		Student student = eligibleStudent();
		student.setCgpa(null);
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(eligiblePlacementDrive()));

		StudentNotEligibleException exception = assertThrows(StudentNotEligibleException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));

		assertEquals("Student is not eligible: Student CGPA is required to check eligibility.",
				exception.getMessage());
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsStudentFromIneligibleDepartment() {
		Long studentId = 1L;
		Long driveId = 2L;
		Student student = eligibleStudent();
		student.setDepartment("History");
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(eligiblePlacementDrive()));

		StudentNotEligibleException exception = assertThrows(StudentNotEligibleException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));

		assertEquals("Student is not eligible: Student department 'History' is not included in the placement drive's "
				+ "eligible departments.", exception.getMessage());
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsMismatchedGraduationYear() {
		Long studentId = 1L;
		Long driveId = 2L;
		Student student = eligibleStudent();
		student.setGraduationYear(2026);
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(eligiblePlacementDrive()));

		StudentNotEligibleException exception = assertThrows(StudentNotEligibleException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));

		assertEquals("Student is not eligible: Student graduation year must match the placement drive's graduation "
				+ "year (2027).", exception.getMessage());
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsUnknownStudent() {
		Long studentId = 1L;
		when(studentRepository.findById(studentId)).thenReturn(Optional.empty());

		assertThrows(StudentNotFoundException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, 2L)));
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsUnknownPlacementDrive() {
		Long studentId = 1L;
		Long driveId = 2L;
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(new Student()));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.empty());

		assertThrows(PlacementDriveNotFoundException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void applyForPlacementDriveRejectsDuplicateApplication() {
		Long studentId = 1L;
		Long driveId = 2L;
		when(studentRepository.findById(studentId)).thenReturn(Optional.of(eligibleStudent()));
		when(placementDriveRepository.findById(driveId)).thenReturn(Optional.of(eligiblePlacementDrive()));
		when(placementApplicationRepository.existsByStudentIdAndPlacementDriveId(studentId, driveId))
				.thenReturn(true);

		assertThrows(DuplicatePlacementApplicationException.class,
				() -> placementApplicationService.applyForPlacementDrive(request(studentId, driveId)));
		verify(placementApplicationRepository, never()).save(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void updateApplicationStatusPreservesApplicationId() {
		Long id = 4L;
		PlacementApplication application = new PlacementApplication();
		application.setId(id);
		PlacementApplicationStatusUpdateDTO request = new PlacementApplicationStatusUpdateDTO();
		request.setStatus("SHORTLISTED");
		when(placementApplicationRepository.findById(id)).thenReturn(Optional.of(application));
		when(placementApplicationRepository.save(application)).thenReturn(application);

		PlacementApplication updated = placementApplicationService.updateApplicationStatus(id, request);

		assertSame(application, updated);
		assertEquals(id, updated.getId());
		assertEquals("SHORTLISTED", updated.getStatus());
	}

	@Test
	void getApplicationByIdRejectsMissingApplication() {
		Long id = 4L;
		when(placementApplicationRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(PlacementApplicationNotFoundException.class,
				() -> placementApplicationService.getApplicationById(id));
	}

	private PlacementApplicationRequestDTO request(Long studentId, Long driveId) {
		PlacementApplicationRequestDTO request = new PlacementApplicationRequestDTO();
		request.setStudentId(studentId);
		request.setPlacementDriveId(driveId);
		return request;
	}

	private Student eligibleStudent() {
		Student student = new Student();
		student.setDepartment("Computer Science");
		student.setCgpa(new BigDecimal("8.00"));
		student.setGraduationYear(2027);
		return student;
	}

	private PlacementDrive eligiblePlacementDrive() {
		PlacementDrive placementDrive = new PlacementDrive();
		placementDrive.setMinimumCgpa(new BigDecimal("7.50"));
		placementDrive.setEligibleDepartments("Computer Science,Data Science");
		placementDrive.setGraduationYear(2027);
		return placementDrive;
	}
}
