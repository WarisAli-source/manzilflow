package com.manzilflow.support;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;

/** Shared configuration for tests that run with the default profile and the real login security service. */
@ExtendWith(CleanDatabaseExtension.class)
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:shareddefault;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
public abstract class DefaultApiTests {
}
