package com.campus.placement;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.security.jwt-secret=CampusPlacement-Test-Key-Only-Not-For-Prod-2026")
class PlacementApplicationTests {

	@Test
	void contextLoads() {
	}

}
