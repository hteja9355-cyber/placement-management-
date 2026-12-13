package com.campus.placement.repository;

import com.campus.placement.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyRepository extends JpaRepository<Company, Long> {

	boolean existsByCompanyName(String companyName);

	boolean existsByCompanyNameAndIdNot(String companyName, Long id);
}
