package com.campus.placement.repository;

import java.util.List;

import com.campus.placement.entity.PlacementApplication;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlacementApplicationRepository extends JpaRepository<PlacementApplication, Long> {
	boolean existsByStudentIdAndPlacementDriveId(Long studentId, Long placementDriveId);

	List<PlacementApplication> findByStudentId(Long studentId);

	List<PlacementApplication> findByPlacementDriveId(Long placementDriveId);
}
