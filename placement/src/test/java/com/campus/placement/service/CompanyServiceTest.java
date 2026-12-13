package com.campus.placement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.campus.placement.dto.CompanyRequestDTO;
import com.campus.placement.entity.Company;
import com.campus.placement.exception.CompanyAlreadyExistsException;
import com.campus.placement.exception.CompanyNotFoundException;
import com.campus.placement.repository.CompanyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CompanyServiceTest {

	@Mock
	private CompanyRepository companyRepository;

	@InjectMocks
	private CompanyService companyService;

	@Test
	void createCompanySavesCompanyWhenNameIsUnique() {
		CompanyRequestDTO request = request("Example Corp");
		when(companyRepository.save(org.mockito.ArgumentMatchers.any(Company.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		Company company = companyService.createCompany(request);

		assertEquals("Example Corp", company.getCompanyName());
		assertEquals("Technology", company.getIndustry());
		verify(companyRepository).existsByCompanyName("Example Corp");
		verify(companyRepository).save(org.mockito.ArgumentMatchers.any(Company.class));
	}

	@Test
	void createCompanyRejectsDuplicateName() {
		when(companyRepository.existsByCompanyName("Example Corp")).thenReturn(true);

		assertThrows(CompanyAlreadyExistsException.class,
				() -> companyService.createCompany(request("Example Corp")));
		verify(companyRepository, never()).save(org.mockito.ArgumentMatchers.any(Company.class));
	}

	@Test
	void getCompanyByIdReturnsCompany() {
		Long id = 1L;
		Company company = new Company();
		when(companyRepository.findById(id)).thenReturn(Optional.of(company));

		assertSame(company, companyService.getCompanyById(id));
	}

	@Test
	void getCompanyByIdRejectsMissingCompany() {
		Long id = 1L;
		when(companyRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(CompanyNotFoundException.class, () -> companyService.getCompanyById(id));
	}

	@Test
	void updateCompanySavesUpdatedDetails() {
		Long id = 1L;
		Company company = new Company();
		CompanyRequestDTO request = request("Updated Corp");
		when(companyRepository.findById(id)).thenReturn(Optional.of(company));
		when(companyRepository.save(company)).thenReturn(company);

		Company updatedCompany = companyService.updateCompany(id, request);

		assertSame(company, updatedCompany);
		assertEquals("Updated Corp", company.getCompanyName());
		assertEquals("Technology", company.getIndustry());
		assertEquals("https://example.com", company.getWebsite());
		assertEquals("Remote", company.getLocation());
		assertEquals("Example company", company.getDescription());
		verify(companyRepository).existsByCompanyNameAndIdNot("Updated Corp", id);
		verify(companyRepository).save(company);
	}

	@Test
	void updateCompanyRejectsDuplicateNameFromAnotherCompany() {
		Long id = 1L;
		when(companyRepository.findById(id)).thenReturn(Optional.of(new Company()));
		when(companyRepository.existsByCompanyNameAndIdNot("Example Corp", id)).thenReturn(true);

		assertThrows(CompanyAlreadyExistsException.class,
				() -> companyService.updateCompany(id, request("Example Corp")));
		verify(companyRepository, never()).save(org.mockito.ArgumentMatchers.any(Company.class));
	}

	@Test
	void deleteCompanyDeletesExistingCompany() {
		Long id = 1L;
		Company company = new Company();
		when(companyRepository.findById(id)).thenReturn(Optional.of(company));

		companyService.deleteCompany(id);

		verify(companyRepository).delete(company);
	}

	@Test
	void deleteCompanyRejectsMissingCompany() {
		Long id = 1L;
		when(companyRepository.findById(id)).thenReturn(Optional.empty());

		assertThrows(CompanyNotFoundException.class, () -> companyService.deleteCompany(id));
		verify(companyRepository, never()).delete(org.mockito.ArgumentMatchers.any(Company.class));
	}

	private CompanyRequestDTO request(String companyName) {
		CompanyRequestDTO request = new CompanyRequestDTO();
		request.setCompanyName(companyName);
		request.setIndustry("Technology");
		request.setWebsite("https://example.com");
		request.setLocation("Remote");
		request.setDescription("Example company");
		return request;
	}
}
