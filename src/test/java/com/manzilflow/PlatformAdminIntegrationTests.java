package com.manzilflow;

import java.time.LocalDate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.entity.OtpPurpose;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The local profile keeps a readable copy of each code, which stands in for the SMS.
@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:platform;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true",
        "app.otp.store-plain-text=true"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class PlatformAdminIntegrationTests {

    private static final String OWNER = "+919800000000";

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    @Test
    void ownerSignsInByPhoneAndRunsACompany() throws Exception {
        anonymous(post("/api/v1/platform/auth/request-otp"),
                "{\"phoneNumber\":\"+919811111111\"}").andExpect(status().isAccepted());
        assertEquals(0, otpChallengeService.localInbox("+919811111111").size());

        anonymous(post("/api/v1/platform/auth/request-otp"),
                "{\"phoneNumber\":\"%s\"}".formatted(OWNER)).andExpect(status().isAccepted());
        String code = otpChallengeService.localInbox(OWNER).getFirst().code();
        assertEquals(code, jdbcTemplate.queryForObject(
                "select plain_code from otp_challenges where recipient = ?", String.class, OWNER));
        String wrong = code.equals("000000") ? "000001" : "000000";
        assertFalse(otpChallengeService.verifyForRecipient(OWNER, OtpPurpose.PLATFORM_LOGIN, wrong));
        String owner = body(anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(OWNER, code))
                .andExpect(status().isOk())).get("accessToken").asText();

        long companyId = body(send(owner, post("/api/v1/platform/companies"), """
                {"companyName":"Gamma","companyEmail":"office@gamma.test",
                 "companyPhone":"+123456789","address":"Main Road","firstName":"Gia",
                 "lastName":"Admin","email":"admin@gamma.test","password":"password123"}""")
                .andExpect(status().isCreated())).get("id").asLong();
        String company = "/api/v1/platform/companies/" + companyId;

        String operator = body(send(owner, post(company + "/session"))
                .andExpect(status().isOk())).get("accessToken").asText();
        long driverId = body(send(operator, post("/api/v1/drivers"), """
                {"driverCode":"D1","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"+14155550100","licenseNumber":"L1",
                 "licenseExpiryDate":"%s"}""".formatted(LocalDate.now().plusYears(1)))
                .andExpect(status().isCreated())).get("id").asLong();

        // The operator account is hidden, and neither side can use the other's routes.
        send(operator, get("/api/v1/users")).andExpect(jsonPath("$.length()").value(1));
        send(owner, get(company)).andExpect(jsonPath("$.users.length()").value(1))
                .andExpect(jsonPath("$.drivers.length()").value(1));
        send(operator, get("/api/v1/platform/companies")).andExpect(status().isForbidden());
        String companyAdmin = jwtService.generateToken("admin@gamma.test");
        send(companyAdmin, get("/api/v1/platform/companies")).andExpect(status().isForbidden());

        send(owner, patch(company + "/drivers/" + driverId + "/status"), "{\"active\":false}")
                .andExpect(status().isNoContent());
        send(operator, get("/api/v1/drivers/" + driverId))
                .andExpect(jsonPath("$.active").value(false));

        // Deactivating the company cuts off its own users at once, but not the owner.
        send(companyAdmin, get("/api/v1/company")).andExpect(status().isOk());
        send(owner, patch(company + "/status"), "{\"active\":false}")
                .andExpect(status().isOk());
        send(companyAdmin, get("/api/v1/company")).andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/auth/login"),
                "{\"email\":\"admin@gamma.test\",\"password\":\"password123\"}")
                .andExpect(status().isUnauthorized());
        send(operator, get("/api/v1/company")).andExpect(status().isOk());

        // A company token signed for a number that is no longer allowed is refused.
        String email = body(send(owner, post(company + "/session"))).get("email").asText();
        String stale = jwtService.generateToken(email, "platformPhone", "+919822222222");
        send(stale, get("/api/v1/company")).andExpect(status().isUnauthorized());
    }

    private ResultActions anonymous(MockHttpServletRequestBuilder request, String content)
            throws Exception {
        return mockMvc.perform(request.contentType("application/json").content(content));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request,
                               String content) throws Exception {
        return send(token, request.contentType("application/json").content(content));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
