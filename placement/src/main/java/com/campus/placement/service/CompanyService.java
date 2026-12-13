package com.campus.placement.service;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.campus.placement.dto.CompanyRequestDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.exception.CompanyAlreadyExistsException;
import com.campus.placement.exception.CompanyNotFoundException;
import com.campus.placement.repository.CompanyRepository;

@Service
public class CompanyService {

	private final CompanyRepository companyRepository;

	public CompanyService(CompanyRepository companyRepository) {
		this.companyRepository = companyRepository;
	}

	public Company createCompany(CompanyRequestDTO request) {
		if (companyRepository.existsByCompanyName(request.getCompanyName())) {
			throw new CompanyAlreadyExistsException("A company with this name already exists.");
		}

		Company company = toCompany(request);
		try {
			return companyRepository.save(company);
		} catch (DataIntegrityViolationException exception) {
			throw new CompanyAlreadyExistsException("A company with this name already exists.");
		}
	}

	public List<Company> getAllCompanies() {
		return companyRepository.findAll();
	}

	public Company getCompanyById(Long id) {
		return companyRepository.findById(id)
				.orElseThrow(() -> new CompanyNotFoundException(id));
	}

	public Company updateCompany(Long id, CompanyRequestDTO request) {
		Company company = getCompanyById(id);
		if (companyRepository.existsByCompanyNameAndIdNot(request.getCompanyName(), id)) {
			throw new CompanyAlreadyExistsException("A company with this name already exists.");
		}

		company.setCompanyName(request.getCompanyName());
		company.setIndustry(request.getIndustry());
		company.setWebsite(request.getWebsite());
		company.setLocation(request.getLocation());
		company.setDescription(request.getDescription());

		try {
			return companyRepository.save(company);
		} catch (DataIntegrityViolationException exception) {
			throw new CompanyAlreadyExistsException("A company with this name already exists.");
		}
	}

	public void deleteCompany(Long id) {
		companyRepository.delete(getCompanyById(id));
	}

	private Company toCompany(CompanyRequestDTO request) {
		Company company = new Company();
		company.setCompanyName(request.getCompanyName());
		company.setIndustry(request.getIndustry());
		company.setWebsite(request.getWebsite());
		company.setLocation(request.getLocation());
		company.setDescription(request.getDescription());
		return company;
	}
}
