package com.circleup.auth.config;

import com.circleup.auth.service.AdminBootstrapService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Startup runner that triggers opt-in ROLE_ADMIN provisioning only when explicitly enabled.
 */
@Component
@ConditionalOnProperty(prefix = "circleup.admin-bootstrap", name = "enabled", havingValue = "true")
public class AdminBootstrapRunner implements ApplicationRunner {

	private final AdminBootstrapService adminBootstrapService;

	public AdminBootstrapRunner(AdminBootstrapService adminBootstrapService) {
		this.adminBootstrapService = adminBootstrapService;
	}

	@Override
	public void run(ApplicationArguments args) {
		adminBootstrapService.bootstrapIfEnabled();
	}
}
