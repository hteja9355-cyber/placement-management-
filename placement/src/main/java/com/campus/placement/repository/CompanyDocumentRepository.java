package com.campus.placement.repository;

import java.util.List;

import com.campus.placement.entity.CompanyDocument;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyDocumentRepository extends JpaRepository<CompanyDocument, Long> {

	List<CompanyDocument> findAllByCompany_IdOrderByUploadedAtDesc(Long companyId);

	List<CompanyDocument> findAllByOrderByUploadedAtDesc();
}
