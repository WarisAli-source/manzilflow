package com.manzilflow.support;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Shared configuration for tests that need the "local" profile (readable OTP inbox).
 * Every subclass with the same configuration reuses one cached Spring context.
 */
@ExtendWith(CleanDatabaseExtension.class)
@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sharedlocal;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true",
        "app.otp.store-plain-text=true"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
public abstract class LocalApiTests {
}
