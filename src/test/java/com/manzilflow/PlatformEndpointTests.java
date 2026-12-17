package com.manzilflow;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.notification.entity.EmailOutbox;
import com.manzilflow.notification.repository.EmailOutboxRepository;
import com.manzilflow.platform.entity.Announcement;
import com.manzilflow.platform.repository.AnnouncementRepository;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Complements PlatformAdminIntegrationTests: failure and edge paths for the platform
// surface. The local profile keeps a readable copy of each code, which stands in for SMS.
// Tests share one database, so every company uses a unique slug and list assertions
// look entries up by id instead of assuming global counts.
@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:platformeps;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true",
        "app.otp.store-plain-text=true"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class PlatformEndpointTests {

    private static final String OWNER = "+919800000000";
    private static final long MISSING = 999_999L;

    // Platform sign-in codes are capped at five issues per 15 minutes, so the owner
    // token is obtained once through the OTP flow and reused by every test.
    private static String platformToken;

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmailOutboxRepository emailOutboxRepository;

    @Autowired
    private AnnouncementRepository announcementRepository;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    // ---- PlatformAuthController ----

    @Test
    void nonAdminPhoneGetsSilentAcceptButNoCodeAndVerifyFails() throws Exception {
        String stranger = "+919811222333";
        // Same 202 as the owner, so the owner's number cannot be probed, but no code.
        anonymous(post("/api/v1/platform/auth/request-otp"),
                "{\"phoneNumber\":\"%s\"}".formatted(stranger))
                .andExpect(status().isAccepted());
        assertEquals(0, otpChallengeService.localInbox(stranger).size());
        anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"123456\"}".formatted(stranger))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid credentials"));

        // Malformed input is a validation error, not the silent accept.
        anonymous(post("/api/v1/platform/auth/request-otp"),
                "{\"phoneNumber\":\"9811222333\"}").andExpect(status().isBadRequest());
        anonymous(post("/api/v1/platform/auth/request-otp"), "{}")
                .andExpect(status().isBadRequest());
        anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"12345\"}".formatted(OWNER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wrongOtpRejectedThenCorrectCodeSignsInAndCannotBeReplayed() throws Exception {
        anonymous(post("/api/v1/platform/auth/request-otp"),
                "{\"phoneNumber\":\"%s\"}".formatted(OWNER)).andExpect(status().isAccepted());
        String code = otpChallengeService.localInbox(OWNER).getFirst().code();
        String wrong = code.equals("000000") ? "000001" : "000000";
        anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(OWNER, wrong))
                .andExpect(status().isUnauthorized());

        JsonNode session = body(anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(OWNER, code))
                .andExpect(status().isOk()));
        assertEquals(OWNER, session.get("phoneNumber").asText());
        assertEquals("SUPER_ADMIN", session.get("role").asText());
        platformToken = session.get("accessToken").asText();

        // A consumed code does not sign in twice.
        anonymous(post("/api/v1/platform/auth/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(OWNER, code))
                .andExpect(status().isUnauthorized());
    }

    // ---- authorization across the platform surface ----

    @Test
    void unauthenticatedRequestsAre401AcrossPlatformSurface() throws Exception {
        mockMvc.perform(get("/api/v1/platform/companies")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/companies/overview"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/analytics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/audit")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/payments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/announcements"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/platform/email-outbox"))
                .andExpect(status().isUnauthorized());
        // Even the banner list needs a signed-in user; it is not public.
        mockMvc.perform(get("/api/v1/announcements/active"))
                .andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/platform/companies"), "{}")
                .andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/platform/announcements"), "{\"message\":\"hi\"}")
                .andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/platform/companies/1/session"), "")
                .andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/platform/email-outbox/1/retry"), "")
                .andExpect(status().isUnauthorized());
        anonymous(patch("/api/v1/platform/announcements/1"), "{\"active\":false}")
                .andExpect(status().isUnauthorized());
        // A garbage bearer token is treated as no token.
        send("not-a-real-token", get("/api/v1/platform/companies"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void companyAdminTokenIsForbiddenOnPlatformEndpoints() throws Exception {
        long companyId = createCompany("forbco");
        String admin = jwtService.generateToken("admin@forbco.test");
        String company = "/api/v1/platform/companies/" + companyId;

        send(admin, get("/api/v1/platform/companies")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/companies/overview"))
                .andExpect(status().isForbidden());
        send(admin, get(company)).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/analytics")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/audit")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/payments")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/announcements")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/platform/email-outbox")).andExpect(status().isForbidden());
        send(admin, patch(company + "/status"), "{\"active\":false}")
                .andExpect(status().isForbidden());
        send(admin, post("/api/v1/platform/announcements"), "{\"message\":\"hi\"}")
                .andExpect(status().isForbidden());
        send(admin, post(company + "/session")).andExpect(status().isForbidden());
        send(admin, post("/api/v1/platform/email-outbox/1/retry"))
                .andExpect(status().isForbidden());

        // The one platform-adjacent route a company user may read is the banner list.
        send(admin, get("/api/v1/announcements/active")).andExpect(status().isOk());
    }

    // ---- PlatformCompanyController ----

    @Test
    void createListDetailAndDuplicateCompanyRejected() throws Exception {
        String owner = platformToken();
        JsonNode created = body(send(owner, post("/api/v1/platform/companies"),
                companyJson("Eps Alpha", "alphaeps", "+14155550201"))
                .andExpect(status().isCreated()));
        long companyId = created.get("id").asLong();
        assertEquals("Eps Alpha", created.get("name").asText());
        assertEquals("office@alphaeps.test", created.get("email").asText());
        assertTrue(created.get("active").asBoolean());

        JsonNode listed = findById(body(send(owner, get("/api/v1/platform/companies"))
                .andExpect(status().isOk())), companyId);
        assertNotNull(listed);
        assertEquals("Eps Alpha", listed.get("name").asText());

        JsonNode detail = body(send(owner, get("/api/v1/platform/companies/" + companyId))
                .andExpect(status().isOk()));
        assertEquals(1, detail.get("users").size());
        assertEquals("admin@alphaeps.test", detail.get("users").get(0).get("email").asText());
        assertEquals(0, detail.get("drivers").size());
        assertEquals(0, detail.get("vehicles").size());

        // Duplicate company email, then duplicate admin email under a fresh company.
        send(owner, post("/api/v1/platform/companies"), """
                {"companyName":"Copy","companyEmail":"office@alphaeps.test",
                 "companyPhone":"+14155550202","address":"Main Road","firstName":"Cal",
                 "lastName":"Admin","email":"other@alphaeps.test","password":"password123"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Company email already registered"));
        send(owner, post("/api/v1/platform/companies"), """
                {"companyName":"Copy Two","companyEmail":"office@copyeps.test",
                 "companyPhone":"+14155550203","address":"Main Road","firstName":"Cal",
                 "lastName":"Admin","email":"admin@alphaeps.test","password":"password123"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("User email already registered"));

        // Validation: bad admin email and a short password.
        send(owner, post("/api/v1/platform/companies"), """
                {"companyName":"Bad","companyEmail":"office@badeps.test",
                 "companyPhone":"+14155550204","address":"Main Road","firstName":"Cal",
                 "lastName":"Admin","email":"not-an-email","password":"password123"}""")
                .andExpect(status().isBadRequest());
        send(owner, post("/api/v1/platform/companies"), """
                {"companyName":"Bad","companyEmail":"office@badeps.test",
                 "companyPhone":"+14155550204","address":"Main Road","firstName":"Cal",
                 "lastName":"Admin","email":"admin@badeps.test","password":"short"}""")
                .andExpect(status().isBadRequest());

        send(owner, get("/api/v1/platform/companies/" + MISSING))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Company not found"));
    }

    @Test
    void updateCompanyNormalizesEmailAndRejectsConflicts() throws Exception {
        String owner = platformToken();
        long first = createCompany("updone");
        long second = createCompany("updtwo");
        String path = "/api/v1/platform/companies/" + first;

        JsonNode updated = body(send(owner, put(path), """
                {"companyName":"Upd One Renamed","email":"OFFICE@UPDONE-NEW.test",
                 "phone":"+14155550211","gstNumber":"GST123","address":"New Road"}""")
                .andExpect(status().isOk()));
        assertEquals("Upd One Renamed", updated.get("name").asText());
        assertEquals("office@updone-new.test", updated.get("email").asText());
        assertEquals("GST123", updated.get("gstNumber").asText());

        send(owner, put("/api/v1/platform/companies/" + MISSING), """
                {"companyName":"Ghost","email":"office@ghosteps.test",
                 "phone":"+14155550212","address":"Nowhere"}""")
                .andExpect(status().isNotFound());
        send(owner, put(path), """
                {"companyName":"Upd One","email":"not-an-email",
                 "phone":"+14155550211","address":"New Road"}""")
                .andExpect(status().isBadRequest());
        // Taking another company's email hits the unique constraint.
        send(owner, put(path), """
                {"companyName":"Upd One","email":"office@updtwo.test",
                 "phone":"+14155550211","address":"New Road"}""")
                .andExpect(status().isConflict());
        assertEquals(second, findById(body(send(owner, get("/api/v1/platform/companies"))),
                second).get("id").asLong());
    }

    @Test
    void planUpdateNormalizesAndValidates() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("planco");
        String path = "/api/v1/platform/companies/" + companyId + "/plan";

        send(owner, put(path), """
                {"planName":" growth ","maxDrivers":5,"maxShipmentsPerMonth":500,
                 "monthlyPrice":1499.50}""").andExpect(status().isOk());
        JsonNode item = overviewItem(owner, companyId);
        assertEquals("GROWTH", item.get("planName").asText());
        assertEquals(5, item.get("maxDrivers").asInt());
        assertEquals(500, item.get("maxShipmentsPerMonth").asInt());
        assertEquals(1499.50, item.get("monthlyPrice").asDouble(), 0.001);

        // Any plan name is accepted (there is no fixed catalogue) and the limits and
        // price may be omitted, which clears them back to unset.
        send(owner, put(path), "{\"planName\":\"bespoke\"}").andExpect(status().isOk());
        item = overviewItem(owner, companyId);
        assertEquals("BESPOKE", item.get("planName").asText());
        assertTrue(item.get("maxDrivers").isNull());
        assertTrue(item.get("monthlyPrice").isNull());

        send(owner, put(path), "{\"planName\":\"  \"}").andExpect(status().isBadRequest());
        send(owner, put(path), "{\"planName\":\"X\",\"maxDrivers\":0}")
                .andExpect(status().isBadRequest());
        send(owner, put(path), "{\"planName\":\"X\",\"maxShipmentsPerMonth\":-1}")
                .andExpect(status().isBadRequest());
        send(owner, put(path), "{\"planName\":\"X\",\"monthlyPrice\":-0.01}")
                .andExpect(status().isBadRequest());
        send(owner, put(path), "{\"planName\":\"" + "x".repeat(31) + "\"}")
                .andExpect(status().isBadRequest());
        send(owner, put("/api/v1/platform/companies/" + MISSING + "/plan"),
                "{\"planName\":\"X\"}").andExpect(status().isNotFound());
    }

    @Test
    void overviewReflectsCompanyPlanAndDormancy() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("overco");
        send(owner, put("/api/v1/platform/companies/" + companyId + "/plan"),
                "{\"planName\":\"PRO\",\"monthlyPrice\":777}").andExpect(status().isOk());

        JsonNode overview = body(send(owner, get("/api/v1/platform/companies/overview"))
                .andExpect(status().isOk()));
        assertTrue(overview.get("companies").asLong() >= 1);
        assertTrue(overview.get("activeCompanies").asLong() >= 1);
        assertTrue(overview.get("monthlyRecurring").asDouble() >= 777.0);

        JsonNode item = overviewItem(owner, companyId);
        assertEquals("PRO", item.get("planName").asText());
        assertTrue(item.get("active").asBoolean());
        // No shipments yet, so the company counts as dormant.
        assertTrue(item.get("dormant").asBoolean());
        assertEquals(0, item.get("totalShipments").asLong());
        assertEquals(1, item.get("users").asLong());
        assertEquals(0, item.get("vehicles").asLong());
        assertTrue(item.get("paidUntil").isNull());
    }

    @Test
    void passwordResetFlowAndFailures() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("passco");
        long userId = firstUserId(owner, companyId);
        String path = "/api/v1/platform/companies/" + companyId + "/users/" + userId
                + "/password";

        send(owner, put(path), "{\"password\":\"short\"}").andExpect(status().isBadRequest());
        send(owner, put(path), "{}").andExpect(status().isBadRequest());
        send(owner, put("/api/v1/platform/companies/" + companyId + "/users/" + MISSING
                + "/password"), "{\"password\":\"newpassword123\"}")
                .andExpect(status().isNotFound());
        send(owner, put("/api/v1/platform/companies/" + MISSING + "/users/" + userId
                + "/password"), "{\"password\":\"newpassword123\"}")
                .andExpect(status().isNotFound());

        send(owner, put(path), "{\"password\":\"newpassword123\"}")
                .andExpect(status().isNoContent());
        // The old password no longer signs in; the new one reaches the code challenge.
        anonymous(post("/api/v1/auth/login"),
                "{\"email\":\"admin@passco.test\",\"password\":\"password123\"}")
                .andExpect(status().isUnauthorized());
        anonymous(post("/api/v1/auth/login"),
                "{\"email\":\"admin@passco.test\",\"password\":\"newpassword123\"}")
                .andExpect(status().isAccepted());
    }

    @Test
    void userStatusToggleAndCrossCompanyNotFound() throws Exception {
        String owner = platformToken();
        long first = createCompany("usera");
        long second = createCompany("userb");
        long userId = firstUserId(owner, first);
        String path = "/api/v1/platform/companies/" + first + "/users/" + userId + "/status";
        String admin = jwtService.generateToken("admin@usera.test");

        send(owner, patch(path), "{}").andExpect(status().isBadRequest());
        send(owner, patch("/api/v1/platform/companies/" + first + "/users/" + MISSING
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());
        send(owner, patch("/api/v1/platform/companies/" + MISSING + "/users/" + userId
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());
        // The same user id under another company is not found, not toggled.
        send(owner, patch("/api/v1/platform/companies/" + second + "/users/" + userId
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());

        send(admin, get("/api/v1/company")).andExpect(status().isOk());
        send(owner, patch(path), "{\"active\":false}").andExpect(status().isNoContent());
        JsonNode detail = body(send(owner, get("/api/v1/platform/companies/" + first)));
        assertFalse(detail.get("users").get(0).get("enabled").asBoolean());
        // Disabling cuts off the already-issued token at once.
        send(admin, get("/api/v1/company")).andExpect(status().isUnauthorized());

        send(owner, patch(path), "{\"active\":true}").andExpect(status().isNoContent());
        send(admin, get("/api/v1/company")).andExpect(status().isOk());
    }

    @Test
    void driverAndVehicleStatusAndNotFound() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("fleetco");
        long otherId = createCompany("fleetcross");
        String admin = jwtService.generateToken("admin@fleetco.test");
        String nextYear = LocalDate.now().plusYears(1).toString();
        long driverId = body(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"FD1","firstName":"Fay","lastName":"Driver",
                 "phoneNumber":"+14155550221","licenseNumber":"FL1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isCreated())).get("id").asLong();
        long vehicleId = body(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"FV1","vehicleType":"Van","capacity":800,
                 "registrationNumber":"FR1","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear)).andExpect(status().isCreated())).get("id").asLong();
        String base = "/api/v1/platform/companies/" + companyId;

        send(owner, patch(base + "/drivers/" + driverId + "/status"), "{}")
                .andExpect(status().isBadRequest());
        send(owner, patch(base + "/drivers/" + MISSING + "/status"), "{\"active\":false}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Driver not found"));
        send(owner, patch(base + "/vehicles/" + MISSING + "/status"), "{\"active\":false}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Vehicle not found"));
        send(owner, patch("/api/v1/platform/companies/" + MISSING + "/drivers/" + driverId
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());
        // Cross-company ids are not found under the other company.
        send(owner, patch("/api/v1/platform/companies/" + otherId + "/drivers/" + driverId
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());
        send(owner, patch("/api/v1/platform/companies/" + otherId + "/vehicles/" + vehicleId
                + "/status"), "{\"active\":false}").andExpect(status().isNotFound());

        send(owner, patch(base + "/drivers/" + driverId + "/status"), "{\"active\":false}")
                .andExpect(status().isNoContent());
        send(owner, patch(base + "/vehicles/" + vehicleId + "/status"), "{\"active\":false}")
                .andExpect(status().isNoContent());
        JsonNode detail = body(send(owner, get(base)));
        assertFalse(detail.get("drivers").get(0).get("active").asBoolean());
        assertFalse(detail.get("vehicles").get(0).get("active").asBoolean());

        send(owner, patch(base + "/drivers/" + driverId + "/status"), "{\"active\":true}")
                .andExpect(status().isNoContent());
        send(owner, patch(base + "/vehicles/" + vehicleId + "/status"), "{\"active\":true}")
                .andExpect(status().isNoContent());
        detail = body(send(owner, get(base)));
        assertTrue(detail.get("drivers").get(0).get("active").asBoolean());
        assertTrue(detail.get("vehicles").get(0).get("active").asBoolean());
    }

    @Test
    void companyStatusToggleAndSessionForSuspendedCompany() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("suspco");
        String base = "/api/v1/platform/companies/" + companyId;
        String admin = jwtService.generateToken("admin@suspco.test");

        send(owner, patch(base + "/status"), "{}").andExpect(status().isBadRequest());
        send(owner, patch("/api/v1/platform/companies/" + MISSING + "/status"),
                "{\"active\":false}").andExpect(status().isNotFound());
        send(owner, post("/api/v1/platform/companies/" + MISSING + "/session"))
                .andExpect(status().isNotFound());

        JsonNode suspended = body(send(owner, patch(base + "/status"), "{\"active\":false}")
                .andExpect(status().isOk()));
        assertFalse(suspended.get("active").asBoolean());
        send(admin, get("/api/v1/company")).andExpect(status().isUnauthorized());

        // There is no guard against opening a session into a suspended company: the
        // operator account is deliberately allowed to work inside an inactive company.
        JsonNode session = body(send(owner, post(base + "/session"))
                .andExpect(status().isOk()));
        assertEquals(companyId, session.get("companyId").asLong());
        String operator = session.get("accessToken").asText();
        send(operator, get("/api/v1/company")).andExpect(status().isOk());
        // The operator is hidden from the platform detail view.
        JsonNode detail = body(send(owner, get(base)));
        assertEquals(1, detail.get("users").size());

        JsonNode restored = body(send(owner, patch(base + "/status"), "{\"active\":true}")
                .andExpect(status().isOk()));
        assertTrue(restored.get("active").asBoolean());
        send(admin, get("/api/v1/company")).andExpect(status().isOk());
    }

    // ---- PlatformInsightsController ----

    @Test
    void analyticsAndAuditFilteredByCompany() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("auditco");
        send(owner, put("/api/v1/platform/companies/" + companyId + "/plan"),
                "{\"planName\":\"AUDITED\"}").andExpect(status().isOk());

        JsonNode analytics = body(send(owner, get("/api/v1/platform/analytics"))
                .andExpect(status().isOk()));
        assertTrue(analytics.get("companies").asLong() >= 1);
        assertTrue(analytics.get("users").asLong() >= 1);
        assertEquals(30, analytics.get("daily").size());
        assertTrue(analytics.get("statuses").isArray());
        assertTrue(analytics.get("signups").isArray());

        JsonNode audit = body(send(owner, get("/api/v1/platform/audit?companyId=" + companyId))
                .andExpect(status().isOk()));
        assertTrue(audit.size() >= 2);
        boolean created = false;
        boolean planChanged = false;
        for (JsonNode entry : audit) {
            assertEquals(companyId, entry.get("companyId").asLong());
            assertEquals("platform:" + OWNER, entry.get("actor").asText());
            created |= "COMPANY_CREATED".equals(entry.get("action").asText());
            planChanged |= "PLAN_CHANGED".equals(entry.get("action").asText());
        }
        assertTrue(created);
        assertTrue(planChanged);

        send(owner, get("/api/v1/platform/audit")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").exists());
        // An unknown company filter is an empty list, not a 404.
        send(owner, get("/api/v1/platform/audit?companyId=" + MISSING))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void paymentsRecordedListedAndValidated() throws Exception {
        String owner = platformToken();
        long companyId = createCompany("payco");
        String path = "/api/v1/platform/companies/" + companyId + "/payments";

        JsonNode payment = body(send(owner, post(path),
                "{\"amount\":999,\"months\":2,\"method\":\"UPI\",\"reference\":\"txn-eps-1\"}")
                .andExpect(status().isOk()));
        long paymentId = payment.get("id").asLong();
        assertEquals(companyId, payment.get("companyId").asLong());
        assertEquals(999.0, payment.get("amount").asDouble(), 0.001);
        assertEquals(2, payment.get("months").asInt());
        assertEquals("UPI", payment.get("method").asText());
        assertEquals("txn-eps-1", payment.get("reference").asText());
        assertTrue(LocalDate.parse(overviewItem(owner, companyId).get("paidUntil").asText())
                .isAfter(LocalDate.now(ZoneOffset.UTC)));

        // A blank method defaults to MANUAL and a blank reference to none.
        JsonNode second = body(send(owner, post(path),
                "{\"amount\":100,\"months\":1,\"method\":\" \",\"reference\":\"\"}")
                .andExpect(status().isOk()));
        assertEquals("MANUAL", second.get("method").asText());
        assertTrue(second.get("reference").isNull());

        JsonNode listed = findById(body(send(owner, get("/api/v1/platform/payments"))
                .andExpect(status().isOk())), paymentId);
        assertNotNull(listed);
        assertEquals(companyId, listed.get("companyId").asLong());

        send(owner, post(path), "{\"amount\":0,\"months\":1}")
                .andExpect(status().isBadRequest());
        send(owner, post(path), "{\"amount\":-5,\"months\":1}")
                .andExpect(status().isBadRequest());
        send(owner, post(path), "{\"months\":1}").andExpect(status().isBadRequest());
        send(owner, post(path), "{\"amount\":100,\"months\":0}")
                .andExpect(status().isBadRequest());
        send(owner, post(path), "{\"amount\":100,\"months\":37}")
                .andExpect(status().isBadRequest());
        send(owner, post(path), "{\"amount\":100}").andExpect(status().isBadRequest());
        send(owner, post("/api/v1/platform/companies/" + MISSING + "/payments"),
                "{\"amount\":100,\"months\":1}").andExpect(status().isNotFound());
    }

    @Test
    void announcementLifecycleAndActiveListing() throws Exception {
        String owner = platformToken();
        createCompany("annco");
        String admin = jwtService.generateToken("admin@annco.test");

        // Severity is case-insensitive and stored upper-case; days sets an expiry.
        JsonNode posted = body(send(owner, post("/api/v1/platform/announcements"),
                "{\"message\":\"Eps maintenance tonight\",\"severity\":\"warning\",\"days\":2}")
                .andExpect(status().isOk()));
        long announcementId = posted.get("id").asLong();
        assertEquals("WARNING", posted.get("severity").asText());
        assertTrue(posted.get("active").asBoolean());
        assertFalse(posted.get("expiresAt").isNull());

        assertNotNull(findById(body(send(owner, get("/api/v1/platform/announcements"))
                .andExpect(status().isOk())), announcementId));
        assertNotNull(findById(body(send(admin, get("/api/v1/announcements/active"))
                .andExpect(status().isOk())), announcementId));

        JsonNode hidden = body(send(owner,
                patch("/api/v1/platform/announcements/" + announcementId),
                "{\"active\":false}").andExpect(status().isOk()));
        assertFalse(hidden.get("active").asBoolean());
        // Hidden from the banner list, still present in the platform list.
        assertNull(findById(body(send(admin, get("/api/v1/announcements/active"))),
                announcementId));
        assertNotNull(findById(body(send(owner, get("/api/v1/platform/announcements"))),
                announcementId));

        send(owner, patch("/api/v1/platform/announcements/" + announcementId),
                "{\"active\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        // Edge: an omitted active flag fails validation instead of silently
        // deactivating the announcement.
        send(owner, patch("/api/v1/platform/announcements/" + announcementId), "{}")
                .andExpect(status().isBadRequest());
        send(owner, patch("/api/v1/platform/announcements/" + MISSING), "{\"active\":true}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Announcement not found"));

        send(owner, post("/api/v1/platform/announcements"),
                "{\"message\":\"Eps bad severity\",\"severity\":\"CRITICAL\"}")
                .andExpect(status().isBadRequest());
        send(owner, post("/api/v1/platform/announcements"), "{\"message\":\"  \"}")
                .andExpect(status().isBadRequest());
        send(owner, post("/api/v1/platform/announcements"),
                "{\"message\":\"" + "x".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());

        // No severity defaults to INFO; days of zero means no expiry.
        JsonNode plain = body(send(owner, post("/api/v1/platform/announcements"),
                "{\"message\":\"Eps plain notice\",\"days\":0}").andExpect(status().isOk()));
        assertEquals("INFO", plain.get("severity").asText());
        assertTrue(plain.get("expiresAt").isNull());
        // An expired announcement stays in the platform list but leaves the banner list.
        Announcement expired = new Announcement();
        expired.setMessage("Eps expired notice");
        expired.setSeverity("INFO");
        expired.setActive(true);
        expired.setExpiresAt(Instant.now().minusSeconds(60));
        expired = announcementRepository.save(expired);
        assertNull(findById(body(send(admin, get("/api/v1/announcements/active"))),
                expired.getId()));
        assertNotNull(findById(body(send(owner, get("/api/v1/platform/announcements"))),
                expired.getId()));

        // Leave it hidden so other tests' banner assertions stay deterministic.
        send(owner, patch("/api/v1/platform/announcements/" + plain.get("id").asLong()),
                "{\"active\":false}").andExpect(status().isOk());
        send(owner, patch("/api/v1/platform/announcements/" + announcementId),
                "{\"active\":false}").andExpect(status().isOk());
    }

    // ---- EmailOutboxController ----

    @Test
    void emailOutboxListRetryAndNotFound() throws Exception {
        String owner = platformToken();
        EmailOutbox failed = outboxRow("eps-failed@outbox.test", "FAILED", 5);
        EmailOutbox sent = outboxRow("eps-sent@outbox.test", "SENT", 1);

        JsonNode rows = body(send(owner, get("/api/v1/platform/email-outbox"))
                .andExpect(status().isOk()));
        JsonNode listed = findById(rows, failed.getId());
        assertNotNull(listed);
        assertEquals("eps-failed@outbox.test", listed.get("to").asText());
        assertEquals("FAILED", listed.get("status").asText());
        assertEquals(5, listed.get("attempts").asInt());
        // Bodies can hold sign-in codes and are never exposed.
        assertFalse(listed.has("textBody"));
        assertFalse(listed.has("htmlBody"));

        send(owner, post("/api/v1/platform/email-outbox/" + failed.getId() + "/retry"))
                .andExpect(status().isNoContent());
        JsonNode requeued = findById(
                body(send(owner, get("/api/v1/platform/email-outbox"))), failed.getId());
        assertEquals("PENDING", requeued.get("status").asText());
        // The retry scheduler may claim the row immediately and record a failed
        // attempt (email delivery is disabled in tests), so allow that one attempt.
        assertTrue(requeued.get("attempts").asInt() <= 1);

        // Retrying an already-sent email is a no-op, not a resend.
        send(owner, post("/api/v1/platform/email-outbox/" + sent.getId() + "/retry"))
                .andExpect(status().isNoContent());
        JsonNode stillSent = findById(
                body(send(owner, get("/api/v1/platform/email-outbox"))), sent.getId());
        assertEquals("SENT", stillSent.get("status").asText());

        // Unknown id is a 404, like every other platform lookup.
        send(owner, post("/api/v1/platform/email-outbox/" + MISSING + "/retry"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Email not found"));
    }

    // ---- helpers ----

    private String platformToken() throws Exception {
        if (platformToken == null) {
            anonymous(post("/api/v1/platform/auth/request-otp"),
                    "{\"phoneNumber\":\"%s\"}".formatted(OWNER))
                    .andExpect(status().isAccepted());
            String code = otpChallengeService.localInbox(OWNER).getFirst().code();
            platformToken = body(anonymous(post("/api/v1/platform/auth/verify"),
                    "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(OWNER, code))
                    .andExpect(status().isOk())).get("accessToken").asText();
        }
        return platformToken;
    }

    private long createCompany(String slug) throws Exception {
        String phone = "+1415555%04d".formatted(Math.floorMod(slug.hashCode(), 10_000));
        return body(send(platformToken(), post("/api/v1/platform/companies"),
                companyJson("Eps " + slug, slug, phone))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private String companyJson(String name, String slug, String phone) {
        return """
                {"companyName":"%s","companyEmail":"office@%s.test","companyPhone":"%s",
                 "address":"Main Road","firstName":"Ada","lastName":"Admin",
                 "email":"admin@%s.test","password":"password123"}"""
                .formatted(name, slug, phone, slug);
    }

    private long firstUserId(String owner, long companyId) throws Exception {
        return body(send(owner, get("/api/v1/platform/companies/" + companyId)))
                .get("users").get(0).get("id").asLong();
    }

    private JsonNode overviewItem(String owner, long companyId) throws Exception {
        JsonNode items = body(send(owner, get("/api/v1/platform/companies/overview")))
                .get("items");
        JsonNode item = findById(items, companyId);
        assertNotNull(item);
        return item;
    }

    private EmailOutbox outboxRow(String to, String status, int attempts) {
        EmailOutbox row = new EmailOutbox();
        row.setEventType("eps-test");
        row.setToAddress(to);
        row.setSubject("Eps outbox subject");
        row.setTextBody("body with a code");
        row.setStatus(status);
        row.setAttempts(attempts);
        row.setLastError("SmtpFailure");
        row.setNextAttemptAt(Instant.now().plusSeconds(3600));
        row.setExpiresAt(Instant.now().plusSeconds(7200));
        if ("SENT".equals(status)) {
            row.setSentAt(Instant.now());
        }
        return emailOutboxRepository.save(row);
    }

    private JsonNode findById(JsonNode array, long id) {
        for (JsonNode entry : array) {
            if (entry.get("id").asLong() == id) {
                return entry;
            }
        }
        return null;
    }

    private ResultActions anonymous(MockHttpServletRequestBuilder request, String content)
            throws Exception {
        return mockMvc.perform(request.contentType("application/json").content(content));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request)
            throws Exception {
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
