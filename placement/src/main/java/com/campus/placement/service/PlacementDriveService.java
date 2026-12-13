package com.campus.placement.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.campus.placement.dto.PlacementDriveRequestDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.entity.PlacementDrive;
import com.campus.placement.exception.CompanyNotFoundException;
import com.campus.placement.exception.PlacementDriveNotFoundException;
import com.campus.placement.repository.CompanyRepository;
import com.campus.placement.repository.PlacementDriveRepository;

@Service
public class PlacementDriveService {

	private final PlacementDriveRepository placementDriveRepository;

	private final CompanyRepository companyRepository;

	public PlacementDriveService(PlacementDriveRepository placementDriveRepository,
			CompanyRepository companyRepository) {
		this.placementDriveRepository = placementDriveRepository;
		this.companyRepository = companyRepository;
	}

	public PlacementDrive createPlacementDrive(PlacementDriveRequestDTO request) {
		Company company = getCompanyById(request.getCompanyId());
		PlacementDrive placementDrive = toPlacementDrive(request, company);
		return placementDriveRepository.save(placementDrive);
	}

	public List<PlacementDrive> getAllPlacementDrives() {
		return placementDriveRepository.findAll();
	}

	public PlacementDrive getPlacementDriveById(Long id) {
		return placementDriveRepository.findById(id)
				.orElseThrow(() -> new PlacementDriveNotFoundException(id));
	}

	public PlacementDrive updatePlacementDrive(Long id, PlacementDriveRequestDTO request) {
		PlacementDrive placementDrive = getPlacementDriveById(id);
		Company company = getCompanyById(request.getCompanyId());

		placementDrive.setCompany(company);
		placementDrive.setJobRole(request.getJobRole());
		placementDrive.setDescription(request.getDescription());
		placementDrive.setLocation(request.getLocation());
		placementDrive.setPackageLpa(request.getPackageLpa());
		placementDrive.setMinimumCgpa(request.getMinimumCgpa());
		placementDrive.setEligibleDepartments(request.getEligibleDepartments());
		placementDrive.setGraduationYear(request.getGraduationYear());
		placementDrive.setApplicationDeadline(request.getApplicationDeadline());

		return placementDriveRepository.save(placementDrive);
	}

	public void deletePlacementDrive(Long id) {
		placementDriveRepository.delete(getPlacementDriveById(id));
	}

	private Company getCompanyById(Long companyId) {
		return companyRepository.findById(companyId)
				.orElseThrow(() -> new CompanyNotFoundException(companyId));
	}

	private PlacementDrive toPlacementDrive(PlacementDriveRequestDTO request, Company company) {
		PlacementDrive placementDrive = new PlacementDrive();
		placementDrive.setCompany(company);
		placementDrive.setJobRole(request.getJobRole());
		placementDrive.setDescription(request.getDescription());
		placementDrive.setLocation(request.getLocation());
		placementDrive.setPackageLpa(request.getPackageLpa());
		placementDrive.setMinimumCgpa(request.getMinimumCgpa());
		placementDrive.setEligibleDepartments(request.getEligibleDepartments());
		placementDrive.setGraduationYear(request.getGraduationYear());
		placementDrive.setApplicationDeadline(request.getApplicationDeadline());
		return placementDrive;
	}
}
