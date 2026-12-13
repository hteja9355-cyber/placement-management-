package com.campus.placement.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class PlacementDriveRequestDTO {

	@NotNull
	private Long companyId;

	@NotBlank
	private String jobRole;

	private String description;

	private String location;

	@DecimalMin("0.0")
	private BigDecimal packageLpa;

	@DecimalMin("0.0")
	private BigDecimal minimumCgpa;

	private String eligibleDepartments;

	private Integer graduationYear;

	private LocalDate applicationDeadline;

	public Long getCompanyId() {
		return companyId;
	}

	public void setCompanyId(Long companyId) {
		this.companyId = companyId;
	}

	public String getJobRole() {
		return jobRole;
	}

	public void setJobRole(String jobRole) {
		this.jobRole = jobRole;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public String getLocation() {
		return location;
	}

	public void setLocation(String location) {
		this.location = location;
	}

	public BigDecimal getPackageLpa() {
		return packageLpa;
	}

	public void setPackageLpa(BigDecimal packageLpa) {
		this.packageLpa = packageLpa;
	}

	public BigDecimal getMinimumCgpa() {
		return minimumCgpa;
	}

	public void setMinimumCgpa(BigDecimal minimumCgpa) {
		this.minimumCgpa = minimumCgpa;
	}

	public String getEligibleDepartments() {
		return eligibleDepartments;
	}

	public void setEligibleDepartments(String eligibleDepartments) {
		this.eligibleDepartments = eligibleDepartments;
	}

	public Integer getGraduationYear() {
		return graduationYear;
	}

	public void setGraduationYear(Integer graduationYear) {
		this.graduationYear = graduationYear;
	}

	public LocalDate getApplicationDeadline() {
		return applicationDeadline;
	}

	public void setApplicationDeadline(LocalDate applicationDeadline) {
		this.applicationDeadline = applicationDeadline;
	}
}
