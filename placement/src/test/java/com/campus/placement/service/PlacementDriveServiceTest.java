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

import com.campus.placement.dto.PlacementDriveRequestDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.entity.PlacementDrive;
import com.campus.placement.exception.CompanyNotFoundException;
import com.campus.placement.exception.PlacementDriveNotFoundException;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.PlacementDriveRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlacementDriveServiceTest {

	@Mock
	private PlacementDriveRepository placementDriveRepository;

	@Mock
	private CompanyRepository companyRepository;

	@InjectMocks
	private PlacementDriveService placementDriveService;

	@Test
	void createPlacementDriveLoadsCompanyAndSavesAllDetails() {
		Long companyId = 2L;
		Company company = new Company();
		when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
		when(placementDriveRepository.save(org.mockito.ArgumentMatchers.any(PlacementDrive.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		PlacementDrive placementDrive = placementDriveService.createPlacementDrive(request(companyId));

		assertSame(company, placementDrive.getCompany());
		assertEquals("Software Engineer", placementDrive.getJobRole());
		assertEquals(new BigDecimal("12.50"), placementDrive.getPackageLpa());
		assertEquals(new BigDecimal("7.50"), placementDrive.getMinimumCgpa());
		assertEquals(LocalDate.of(2026, 12, 31), placementDrive.getApplicationDeadline());
		verify(placementDriveRepository).save(org.mockito.ArgumentMatchers.any(PlacementDrive.class));
	}

	@Test
	void createPlacementDriveRejectsUnknownCompany() {
		Long companyId = 2L;
		when(companyRepository.findById(companyId)).thenReturn(Optional.empty());

		assertThrows(CompanyNotFoundException.class,
				() -> placementDriveService.createPlacementDrive(request(companyId)));
		verify(placementDriveRepository, never()).save(org.mockito.ArgumentMatchers.any(PlacementDrive.class));
	}

	@Test
	void getPlacementDriveByIdRejectsMissingDrive() {
		Long id = 1L;
		when(placementDriveRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(PlacementDriveNotFoundException.class,
				() -> placementDriveService.getPlacementDriveById(id));
	}

	@Test
	void updatePlacementDrivePreservesIdAndUpdatesCompanyAndDetails() {
		Long id = 1L;
		Long companyId = 2L;
		PlacementDrive placementDrive = new PlacementDrive();
		placementDrive.setId(id);
		Company company = new Company();
		when(placementDriveRepository.findById(id)).thenReturn(Optional.of(placementDrive));
		when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
		when(placementDriveRepository.save(placementDrive)).thenReturn(placementDrive);

		PlacementDrive updated = placementDriveService.updatePlacementDrive(id, request(companyId));

		assertSame(placementDrive, updated);
		assertEquals(id, updated.getId());
		assertSame(company, updated.getCompany());
		assertEquals("Software Engineer", updated.getJobRole());
		assertEquals("Computer Science,Data Science", updated.getEligibleDepartments());
	}

	@Test
	void updatePlacementDriveRejectsUnknownCompany() {
		Long id = 1L;
		Long companyId = 2L;
		when(placementDriveRepository.findById(id)).thenReturn(Optional.of(new PlacementDrive()));
		when(companyRepository.findById(companyId)).thenReturn(Optional.empty());

		assertThrows(CompanyNotFoundException.class,
				() -> placementDriveService.updatePlacementDrive(id, request(companyId)));
		verify(placementDriveRepository, never()).save(org.mockito.ArgumentMatchers.any(PlacementDrive.class));
	}

	@Test
	void deletePlacementDriveDeletesExistingDrive() {
		Long id = 1L;
		PlacementDrive placementDrive = new PlacementDrive();
		when(placementDriveRepository.findById(id)).thenReturn(Optional.of(placementDrive));

		placementDriveService.deletePlacementDrive(id);

		verify(placementDriveRepository).delete(placementDrive);
	}

	@Test
	void deletePlacementDriveRejectsMissingDrive() {
		Long id = 1L;
		when(placementDriveRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(PlacementDriveNotFoundException.class,
				() -> placementDriveService.deletePlacementDrive(id));
		verify(placementDriveRepository, never()).delete(org.mockito.ArgumentMatchers.any(PlacementDrive.class));
	}

	private PlacementDriveRequestDTO request(Long companyId) {
		PlacementDriveRequestDTO request = new PlacementDriveRequestDTO();
		request.setCompanyId(companyId);
		request.setJobRole("Software Engineer");
		request.setDescription("Backend engineering role");
		request.setLocation("Remote");
		request.setPackageLpa(new BigDecimal("12.50"));
		request.setMinimumCgpa(new BigDecimal("7.50"));
		request.setEligibleDepartments("Computer Science,Data Science");
		request.setGraduationYear(2027);
		request.setApplicationDeadline(LocalDate.of(2026, 12, 31));
		return request;
	}
}
