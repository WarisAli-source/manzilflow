package com.manzilflow;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The local profile enables the OTP inbox endpoint and readable codes, as in
// DriverAndLifecycleIntegrationTests; the access key is pinned for the inbox test.
@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authfleet;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true",
        "app.otp.local-inbox.access-key=authfleet-test-otp-inbox-key-0123456789"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class AuthCompanyFleetEndpointTests {

    private static final String INBOX_KEY = "authfleet-test-otp-inbox-key-0123456789";
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4'};

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    @Test
    void healthIsPublicAndProtectedEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        send(null, get("/api/v1/company")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/users")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/drivers")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/vehicles")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/dashboard/admin")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/dashboard/dispatcher")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/dispatch/availability")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/dispatch/map")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/logout")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/account/password"), """
                {"currentPassword":"password123","newPassword":"newpassword123"}""")
                .andExpect(status().isUnauthorized());
        send("not-a-real-token", get("/api/v1/company"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registerCreatesCompanyAdminAndRejectsDuplicatesAndInvalidInput() throws Exception {
        JsonNode registered = body(send(null, post("/api/v1/auth/register"), """
                {"companyName":"Rega Freight","companyEmail":"office@rega.test",
                 "companyPhone":"+123456789","gstNumber":"GST-REGA","address":"Main Road",
                 "firstName":"Ada","lastName":"Admin","email":"admin@rega.test",
                 "password":"password123"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.companyId").isNotEmpty())
                .andExpect(jsonPath("$.email").value("admin@rega.test"))
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.mustChangePassword").value(false)));
        send(registered.get("accessToken").asText(), get("/api/v1/company"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Rega Freight"))
                .andExpect(jsonPath("$.gstNumber").value("GST-REGA"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.hasLogo").value(false));

        // Duplicate company email, and duplicate admin email in another case.
        send(null, post("/api/v1/auth/register"), """
                {"companyName":"Copycat","companyEmail":"office@rega.test",
                 "companyPhone":"+123456780","address":"Other Road","firstName":"Cat",
                 "lastName":"Copy","email":"admin@regy.test","password":"password123"}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/register"), """
                {"companyName":"Copycat Two","companyEmail":"office@regz.test",
                 "companyPhone":"+123456781","address":"Other Road","firstName":"Cat",
                 "lastName":"Copy","email":"ADMIN@rega.test","password":"password123"}""")
                .andExpect(status().isBadRequest());

        // Validation: short password, malformed emails, blank company name.
        send(null, post("/api/v1/auth/register"), """
                {"companyName":"Shorty","companyEmail":"office@regshort.test",
                 "companyPhone":"+123456782","address":"Road","firstName":"Sue",
                 "lastName":"Short","email":"admin@regshort.test","password":"short"}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/register"), """
                {"companyName":"Badmail","companyEmail":"not-an-email",
                 "companyPhone":"+123456783","address":"Road","firstName":"Bea",
                 "lastName":"Bad","email":"also-not-an-email","password":"password123"}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/register"), """
                {"companyName":"","companyEmail":"office@regblank.test",
                 "companyPhone":"+123456784","address":"Road","firstName":"Bla",
                 "lastName":"Blank","email":"admin@regblank.test","password":"password123"}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginIssuesOtpAndVerifyLoginCompletesSignIn() throws Exception {
        register("Loginb", "loginb");

        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@loginb.test","password":"wrongpassword"}""")
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/login"), """
                {"email":"nobody@loginb.test","password":"password123"}""")
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/login"), """
                {"email":"not-an-email","password":"password123"}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@loginb.test","password":""}""")
                .andExpect(status().isBadRequest());

        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@loginb.test","password":"password123"}""")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.username").value("admin@loginb.test"))
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        String code = inboxCode("admin@loginb.test");
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"admin@loginb.test","code":"%s"}""".formatted(wrongCode(code)))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"admin@loginb.test","code":"123"}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"nobody@loginb.test","code":"123456"}""")
                .andExpect(status().isUnauthorized());

        String token = body(send(null, post("/api/v1/auth/verify-login"), """
                {"email":"admin@loginb.test","code":"%s"}""".formatted(code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@loginb.test"))
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty()))
                .get("accessToken").asText();
        send(token, get("/api/v1/company")).andExpect(status().isOk());

        // The same code cannot be used twice.
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"admin@loginb.test","code":"%s"}""".formatted(code))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredLoginOtpIsRejected() throws Exception {
        register("Expc", "expc");
        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@expc.test","password":"password123"}""")
                .andExpect(status().isAccepted());
        String code = inboxCode("admin@expc.test");
        jdbcTemplate.update("update otp_challenges set expires_at = ? where recipient = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), "admin@expc.test");
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"admin@expc.test","code":"%s"}""".formatted(code))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void driverOtpSignInCreatesAccountAndRejectsBadCodes() throws Exception {
        String admin = register("Drvd", "drvd");
        createDriver(admin, "DRVD-1", "+919811110001");

        // Unknown numbers get the same answer, so driver numbers cannot be probed.
        send(null, post("/api/v1/auth/driver/request-otp"), """
                {"phoneNumber":"+919811110099"}""")
                .andExpect(status().isAccepted());
        send(null, post("/api/v1/auth/driver/request-otp"), """
                {"phoneNumber":""}""")
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"+919811110099","code":"123456"}""")
                .andExpect(status().isUnauthorized());

        send(null, post("/api/v1/auth/driver/request-otp"), """
                {"phoneNumber":"9811110001"}""")
                .andExpect(status().isAccepted());
        String code = inboxCode("+919811110001");
        send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"+919811110001","code":"%s"}""".formatted(wrongCode(code)))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"+919811110001","code":"12345"}""")
                .andExpect(status().isBadRequest());

        String driver = body(send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"9811110001","code":"%s"}""".formatted(code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DRIVER"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty()))
                .get("accessToken").asText();
        send(driver, get("/api/v1/company"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Drvd"));

        // A used code is dead, but a fresh one signs the same driver in again.
        send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"+919811110001","code":"%s"}""".formatted(code))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/driver/request-otp"), """
                {"phoneNumber":"+919811110001"}""")
                .andExpect(status().isAccepted());
        String secondCode = inboxCode("+919811110001");
        send(null, post("/api/v1/auth/driver/verify"), """
                {"phoneNumber":"+919811110001","code":"%s"}""".formatted(secondCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DRIVER"));
    }

    @Test
    void localOtpInboxRequiresKeyAndReturnsIssuedCodes() throws Exception {
        String admin = register("Inboxe", "inboxe");
        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@inboxe.test","password":"password123"}""")
                .andExpect(status().isAccepted());

        mockMvc.perform(get("/api/v1/local/otp-inbox")
                        .param("recipient", "admin@inboxe.test")
                        .header("X-Local-OTP-Key", INBOX_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].recipient").value("admin@inboxe.test"))
                .andExpect(jsonPath("$[0].purpose").value("USER_LOGIN"))
                .andExpect(jsonPath("$[0].code").isNotEmpty())
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].valid").value(true));
        mockMvc.perform(get("/api/v1/local/otp-inbox")
                        .param("recipient", "nobody@inboxe.test")
                        .header("X-Local-OTP-Key", INBOX_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // A wrong key is refused even for a signed-in admin; missing pieces are 400.
        mockMvc.perform(get("/api/v1/local/otp-inbox")
                        .param("recipient", "admin@inboxe.test")
                        .header("Authorization", "Bearer " + admin)
                        .header("X-Local-OTP-Key", "wrong-key-wrong-key-wrong-key-00"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/local/otp-inbox")
                        .param("recipient", "admin@inboxe.test"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/local/otp-inbox")
                        .header("X-Local-OTP-Key", INBOX_KEY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logoutRevokesToken() throws Exception {
        String admin = register("Logoutf", "logoutf");
        send(admin, get("/api/v1/company")).andExpect(status().isOk());
        send(admin, post("/api/v1/auth/logout")).andExpect(status().isNoContent());
        send(admin, get("/api/v1/company")).andExpect(status().isUnauthorized());
        send(admin, post("/api/v1/auth/logout")).andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordFlow() throws Exception {
        String admin = register("Pwg", "pwg");

        send(admin, post("/api/v1/account/password"), """
                {"currentPassword":"wrongpassword","newPassword":"newpassword123"}""")
                .andExpect(status().isUnauthorized());
        send(admin, post("/api/v1/account/password"), """
                {"currentPassword":"password123","newPassword":"password123"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/account/password"), """
                {"currentPassword":"password123","newPassword":"short"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/account/password"), """
                {"currentPassword":"","newPassword":"newpassword123"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/account/password"), """
                {"currentPassword":"password123","newPassword":"newpassword123"}""")
                .andExpect(status().isNoContent());

        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@pwg.test","password":"password123"}""")
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/auth/login"), """
                {"email":"admin@pwg.test","password":"newpassword123"}""")
                .andExpect(status().isAccepted());

        // A dispatcher replacing the admin-set password clears mustChangePassword.
        String dispatcher = dispatcherToken(admin, "pwg");
        send(dispatcher, post("/api/v1/account/password"), """
                {"currentPassword":"password123","newPassword":"dispatcherpw123"}""")
                .andExpect(status().isNoContent());
        send(null, post("/api/v1/auth/login"), """
                {"email":"dispatcher@pwg.test","password":"dispatcherpw123"}""")
                .andExpect(status().isAccepted());
        send(null, post("/api/v1/auth/verify-login"), """
                {"email":"dispatcher@pwg.test","code":"%s"}"""
                .formatted(inboxCode("dispatcher@pwg.test")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DISPATCHER"))
                .andExpect(jsonPath("$.mustChangePassword").value(false));
    }

    @Test
    void companyProfileUpdateBrandingAndTenantIsolation() throws Exception {
        String admin = register("Coha", "coha");
        register("Cohb", "cohb");
        String dispatcher = dispatcherToken(admin, "coha");

        send(admin, get("/api/v1/company"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Coha"))
                .andExpect(jsonPath("$.email").value("office@coha.test"));
        send(dispatcher, get("/api/v1/company")).andExpect(status().isOk());

        send(admin, put("/api/v1/company"), """
                {"companyName":"Coha Updated","email":"HELLO@coha.test",
                 "phone":"+19876543210","gstNumber":"GST-COHA","address":"New Road"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Coha Updated"))
                .andExpect(jsonPath("$.email").value("hello@coha.test"))
                .andExpect(jsonPath("$.phone").value("+19876543210"));
        // Another company's email cannot be taken, and input is validated.
        send(admin, put("/api/v1/company"), """
                {"companyName":"Coha","email":"office@cohb.test","phone":"+19876543210",
                 "address":"New Road"}""")
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/company"), """
                {"companyName":"","email":"not-an-email","phone":"","address":""}""")
                .andExpect(status().isBadRequest());
        send(dispatcher, put("/api/v1/company"), """
                {"companyName":"Nope","email":"hello@coha.test","phone":"+19876543210",
                 "address":"New Road"}""")
                .andExpect(status().isForbidden());

        send(admin, put("/api/v1/company/branding"), """
                {"brandColor":"#A1B2C3"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").value("#a1b2c3"));
        send(admin, put("/api/v1/company/branding"), """
                {"brandColor":"red"}""")
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/company/branding"), """
                {"brandColor":""}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").isEmpty());
        send(dispatcher, put("/api/v1/company/branding"), """
                {"brandColor":"#112233"}""")
                .andExpect(status().isForbidden());
    }

    @Test
    void companyLogoUploadDownloadAndValidation() throws Exception {
        String admin = register("Logoi", "logoi");
        String otherAdmin = register("Logoj", "logoj");
        String dispatcher = dispatcherToken(admin, "logoi");

        send(admin, get("/api/v1/company/logo")).andExpect(status().isNotFound());
        send(null, get("/api/v1/company/logo")).andExpect(status().isUnauthorized());

        uploadLogo(admin, new MockMultipartFile("file", "logo.png", "image/png", PNG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLogo").value(true));
        byte[] downloaded = send(admin, get("/api/v1/company/logo"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PNG, downloaded);
        send(dispatcher, get("/api/v1/company/logo")).andExpect(status().isOk());
        // The other company has no logo of its own to see.
        send(otherAdmin, get("/api/v1/company/logo")).andExpect(status().isNotFound());

        uploadLogo(admin, new MockMultipartFile("file", "logo.pdf", "application/pdf", PDF))
                .andExpect(status().isBadRequest());
        uploadLogo(admin, new MockMultipartFile("file", "logo.txt", "text/plain", PNG))
                .andExpect(status().isBadRequest());
        uploadLogo(admin, new MockMultipartFile("file", "logo.png", "image/png",
                "not a png".getBytes()))
                .andExpect(status().isBadRequest());
        uploadLogo(admin, new MockMultipartFile("file", "logo.png", "image/png", new byte[0]))
                .andExpect(status().isBadRequest());
        uploadLogo(dispatcher, new MockMultipartFile("file", "logo.png", "image/png", PNG))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCrudRolesAndValidation() throws Exception {
        String admin = register("Userj", "userj");

        long dispatcherId = id(send(admin, post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Dispatcher","email":"dispatcher@userj.test",
                 "password":"password123","role":"DISPATCHER"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("dispatcher@userj.test"))
                .andExpect(jsonPath("$.role").value("DISPATCHER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.driverId").isEmpty()));
        send(admin, get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.email == 'dispatcher@userj.test')]").exists());

        send(admin, post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Again","email":"DISPATCHER@userj.test",
                 "password":"password123","role":"DISPATCHER"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/users"), """
                {"firstName":"Sue","lastName":"Super","email":"sue@userj.test",
                 "password":"password123","role":"SUPERUSER"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/users"), """
                {"firstName":"Sue","lastName":"Short","email":"sue@userj.test",
                 "password":"short","role":"DISPATCHER"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"dee@userj.test",
                 "password":"password123","role":"DRIVER"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Linked","email":"linked@userj.test",
                 "password":"password123","role":"DISPATCHER","driverId":999999}""")
                .andExpect(status().isBadRequest());

        send(admin, put("/api/v1/users/" + dispatcherId), """
                {"firstName":"Samuel","lastName":"Dispatcher",
                 "email":"dispatcher@userj.test","role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Samuel"));
        send(admin, put("/api/v1/users/" + dispatcherId), """
                {"firstName":"Samuel","lastName":"Dispatcher","email":"admin@userj.test",
                 "role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/users/" + dispatcherId), """
                {"firstName":"Samuel","lastName":"Dispatcher",
                 "email":"dispatcher@userj.test","role":"DISPATCHER"}""")
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/users/999999"), """
                {"firstName":"Ghost","lastName":"User","email":"ghost@userj.test",
                 "role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isNotFound());

        String dispatcher = jwtService.generateToken("dispatcher@userj.test");
        send(dispatcher, get("/api/v1/users")).andExpect(status().isForbidden());
        send(dispatcher, post("/api/v1/users"), """
                {"firstName":"Eve","lastName":"Extra","email":"eve@userj.test",
                 "password":"password123","role":"DISPATCHER"}""")
                .andExpect(status().isForbidden());
        send(dispatcher, delete("/api/v1/users/" + dispatcherId))
                .andExpect(status().isForbidden());

        // Deleting disables the account: it stays listed as disabled and loses access.
        send(admin, delete("/api/v1/users/" + dispatcherId))
                .andExpect(status().isNoContent());
        send(admin, get("/api/v1/users"))
                .andExpect(jsonPath("$[?(@.email == 'dispatcher@userj.test' && @.enabled == false)]")
                        .exists());
        send(dispatcher, get("/api/v1/company")).andExpect(status().isUnauthorized());
        send(admin, delete("/api/v1/users/999999")).andExpect(status().isNotFound());
    }

    @Test
    void adminCannotCreateCustomerOrLockThemselvesOut() throws Exception {
        String admin = register("Selfx", "selfx");
        JsonNode users = body(send(admin, get("/api/v1/users")).andExpect(status().isOk()));
        long ownId = -1;
        for (JsonNode user : users) {
            if ("admin@selfx.test".equals(user.get("email").asText())) {
                ownId = user.get("id").asLong();
            }
        }
        assertTrue(ownId > 0);

        send(admin, post("/api/v1/users"), """
                {"firstName":"Cus","lastName":"Tomer","email":"cust@selfx.test",
                 "password":"password123","role":"CUSTOMER"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "CUSTOMER accounts cannot be created or assigned here"));
        send(admin, get("/api/v1/users")).andExpect(jsonPath("$.length()").value(1));

        // Self-demotion, self-disable and self-delete all conflict.
        send(admin, put("/api/v1/users/" + ownId), """
                {"firstName":"Ada","lastName":"Admin","email":"admin@selfx.test",
                 "role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(
                        "You cannot demote or disable your own account"));
        send(admin, put("/api/v1/users/" + ownId), """
                {"firstName":"Ada","lastName":"Admin","email":"admin@selfx.test",
                 "role":"COMPANY_ADMIN","enabled":false}""")
                .andExpect(status().isConflict());
        send(admin, put("/api/v1/users/" + ownId), """
                {"firstName":"Ada","lastName":"Admin","email":"admin@selfx.test",
                 "role":"CUSTOMER","enabled":true}""")
                .andExpect(status().isBadRequest());
        send(admin, delete("/api/v1/users/" + ownId)).andExpect(status().isConflict());

        // Nothing changed, and a harmless self-update still works.
        send(admin, put("/api/v1/users/" + ownId), """
                {"firstName":"Ada","lastName":"Renamed","email":"admin@selfx.test",
                 "role":"COMPANY_ADMIN","enabled":true}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Renamed"))
                .andExpect(jsonPath("$.enabled").value(true));

        // The guard is self-only: another admin can be demoted and disabled.
        long secondId = id(send(admin, post("/api/v1/users"), """
                {"firstName":"Second","lastName":"Admin","email":"second@selfx.test",
                 "password":"password123","role":"COMPANY_ADMIN"}""")
                .andExpect(status().isCreated()));
        send(admin, put("/api/v1/users/" + secondId), """
                {"firstName":"Second","lastName":"Admin","email":"second@selfx.test",
                 "role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isOk());
        send(admin, delete("/api/v1/users/" + secondId))
                .andExpect(status().isNoContent());
    }

    @Test
    void driverPhoneIsUniqueAcrossCompanies() throws Exception {
        String adminA = register("Phna", "phna");
        String adminB = register("Phnb", "phnb");
        String nextYear = LocalDate.now().plusYears(1).toString();
        createDriver(adminA, "PHNA-1", "+14155550301");
        // The normalised digits form is persisted for the DB unique index.
        assertEquals("14155550301", jdbcTemplate.queryForObject(
                "select normalised_phone_number from drivers where driver_code = 'PHNA-1'",
                String.class));

        // Same number, different formatting, different company: rejected,
        // because driver OTP sign-in resolves numbers globally.
        send(adminB, post("/api/v1/drivers"), """
                {"driverCode":"PHNB-1","firstName":"Copy","lastName":"Cat",
                 "phoneNumber":"+1 415-555-0301","licenseNumber":"LIC-B1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Another driver already uses this phone number"));
        send(adminB, get("/api/v1/drivers")).andExpect(jsonPath("$.length()").value(0));

        long bDriver = createDriver(adminB, "PHNB-1", "+14155550302");
        send(adminB, put("/api/v1/drivers/" + bDriver), """
                {"driverCode":"PHNB-1","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"+14155550301","licenseNumber":"LIC-PHNB-1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(adminB, get("/api/v1/drivers/" + bDriver))
                .andExpect(jsonPath("$.phoneNumber").value("+14155550302"));

        // Keeping your own number (reformatted) still works.
        send(adminB, put("/api/v1/drivers/" + bDriver), """
                {"driverCode":"PHNB-1","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"1 415 555 0302","licenseNumber":"LIC-PHNB-1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isOk());
    }

    @Test
    void userTenantIsolationAndDriverLinking() throws Exception {
        String admin = register("Uska", "uska");
        String otherAdmin = register("Uskb", "uskb");
        long driverId = createDriver(admin, "USKA-1", "+14155550201");

        JsonNode driverUser = body(send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"driver@uska.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("DRIVER")));
        assertEquals(driverId, driverUser.get("driverId").asLong());
        long driverUserId = driverUser.get("id").asLong();

        // One login account per driver profile.
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Second","email":"second@uska.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isBadRequest());
        // The other company cannot link to, update, or delete this company's people.
        send(otherAdmin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Stolen","email":"stolen@uskb.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isNotFound());
        send(otherAdmin, put("/api/v1/users/" + driverUserId), """
                {"firstName":"Dee","lastName":"Stolen","email":"driver@uska.test",
                 "role":"DISPATCHER","enabled":true}""")
                .andExpect(status().isNotFound());
        send(otherAdmin, delete("/api/v1/users/" + driverUserId))
                .andExpect(status().isNotFound());
        send(otherAdmin, get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        String driver = jwtService.generateToken("driver@uska.test");
        send(driver, get("/api/v1/users")).andExpect(status().isForbidden());
        send(driver, get("/api/v1/company")).andExpect(status().isOk());
    }

    @Test
    void driverCrudValidationAndDuplicates() throws Exception {
        String admin = register("Drvk", "drvk");
        String nextYear = LocalDate.now().plusYears(1).toString();

        long driverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"DRVK-1","firstName":"Ravi","lastName":"Driver",
                 "phoneNumber":"+14155550211","licenseNumber":"LIC-1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.driverCode").value("DRVK-1"))
                .andExpect(jsonPath("$.active").value(true)));
        long secondId = createDriver(admin, "DRVK-2", "+14155550212");
        send(admin, get("/api/v1/drivers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        send(admin, get("/api/v1/drivers/" + driverId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value("+14155550211"));
        send(admin, get("/api/v1/drivers/999999")).andExpect(status().isNotFound());

        // Duplicate code (any case), duplicate phone, short phone, blank fields.
        send(admin, post("/api/v1/drivers"), """
                {"driverCode":"drvk-1","firstName":"Copy","lastName":"Cat",
                 "phoneNumber":"+14155550219","licenseNumber":"LIC-9",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/drivers"), """
                {"driverCode":"DRVK-3","firstName":"Copy","lastName":"Cat",
                 "phoneNumber":"+1 415-555-0211","licenseNumber":"LIC-9",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/drivers"), """
                {"driverCode":"DRVK-3","firstName":"Short","lastName":"Phone",
                 "phoneNumber":"12345","licenseNumber":"LIC-9",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/drivers"), """
                {"driverCode":"DRVK-3","firstName":"","lastName":"Blank",
                 "phoneNumber":"+14155550218","licenseNumber":"LIC-9"}""")
                .andExpect(status().isBadRequest());

        send(admin, put("/api/v1/drivers/" + driverId), """
                {"driverCode":"DRVK-1","firstName":"Ravi","lastName":"Updated",
                 "phoneNumber":"+14155550213","licenseNumber":"LIC-1B",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Updated"))
                .andExpect(jsonPath("$.phoneNumber").value("+14155550213"));
        send(admin, put("/api/v1/drivers/" + driverId), """
                {"driverCode":"DRVK-2","firstName":"Ravi","lastName":"Updated",
                 "phoneNumber":"+14155550213","licenseNumber":"LIC-1B",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/drivers/999999"), """
                {"driverCode":"DRVK-9","firstName":"Ghost","lastName":"Driver",
                 "phoneNumber":"+14155550217","licenseNumber":"LIC-9",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isNotFound());

        // Dispatchers may read the fleet but not change it; drivers may not list it.
        String dispatcher = dispatcherToken(admin, "drvk");
        send(dispatcher, get("/api/v1/drivers")).andExpect(status().isOk());
        send(dispatcher, get("/api/v1/drivers/" + driverId)).andExpect(status().isOk());
        send(dispatcher, post("/api/v1/drivers"), """
                {"driverCode":"DRVK-4","firstName":"No","lastName":"Way",
                 "phoneNumber":"+14155550216","licenseNumber":"LIC-4",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isForbidden());
        send(dispatcher, delete("/api/v1/drivers/" + secondId))
                .andExpect(status().isForbidden());
        send(admin, post("/api/v1/users"), """
                {"firstName":"Ravi","lastName":"Updated","email":"driver@drvk.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isCreated());
        send(jwtService.generateToken("driver@drvk.test"), get("/api/v1/drivers"))
                .andExpect(status().isForbidden());

        // Deleting deactivates rather than removing the record.
        send(admin, delete("/api/v1/drivers/" + secondId))
                .andExpect(status().isNoContent());
        send(admin, get("/api/v1/drivers/" + secondId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        send(admin, delete("/api/v1/drivers/999999")).andExpect(status().isNotFound());
    }

    @Test
    void driverTenantIsolation() throws Exception {
        String admin = register("Drla", "drla");
        String otherAdmin = register("Drlb", "drlb");
        long driverId = createDriver(admin, "SHARED-1", "+14155550221");
        String nextYear = LocalDate.now().plusYears(1).toString();

        send(otherAdmin, get("/api/v1/drivers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(otherAdmin, get("/api/v1/drivers/" + driverId))
                .andExpect(status().isNotFound());
        send(otherAdmin, put("/api/v1/drivers/" + driverId), """
                {"driverCode":"SHARED-1","firstName":"Stolen","lastName":"Driver",
                 "phoneNumber":"+14155550222","licenseNumber":"LIC-2",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isNotFound());
        send(otherAdmin, delete("/api/v1/drivers/" + driverId))
                .andExpect(status().isNotFound());
        // Driver codes are only unique within a company.
        createDriver(otherAdmin, "SHARED-1", "+14155550222");
        send(admin, get("/api/v1/drivers/" + driverId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void vehicleCrudValidationAndDuplicates() throws Exception {
        String admin = register("Vehm", "vehm");
        String nextYear = LocalDate.now().plusYears(1).toString();

        long vehicleId = id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"VEHM-1","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"REG-1","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehicleNumber").value("VEHM-1"))
                .andExpect(jsonPath("$.active").value(true)));
        long secondId = createVehicle(admin, "VEHM-2", "REG-2");
        send(admin, get("/api/v1/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        send(admin, get("/api/v1/vehicles/" + vehicleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationNumber").value("REG-1"));
        send(admin, get("/api/v1/vehicles/999999")).andExpect(status().isNotFound());

        send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"vehm-1","vehicleType":"Van","capacity":500,
                 "registrationNumber":"REG-9","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"VEHM-3","vehicleType":"Van","capacity":500,
                 "registrationNumber":"reg-1","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"VEHM-3","vehicleType":"Van","capacity":0,
                 "registrationNumber":"REG-9","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"VEHM-3","vehicleType":"","capacity":-5,
                 "registrationNumber":"REG-9"}""")
                .andExpect(status().isBadRequest());

        send(admin, put("/api/v1/vehicles/" + vehicleId), """
                {"vehicleNumber":"VEHM-1","vehicleType":"Trailer","capacity":2000,
                 "registrationNumber":"REG-1B","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleType").value("Trailer"))
                .andExpect(jsonPath("$.registrationNumber").value("REG-1B"));
        send(admin, put("/api/v1/vehicles/" + vehicleId), """
                {"vehicleNumber":"VEHM-2","vehicleType":"Trailer","capacity":2000,
                 "registrationNumber":"REG-1B","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isBadRequest());
        send(admin, put("/api/v1/vehicles/999999"), """
                {"vehicleNumber":"VEHM-9","vehicleType":"Van","capacity":500,
                 "registrationNumber":"REG-9","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isNotFound());

        String dispatcher = dispatcherToken(admin, "vehm");
        send(dispatcher, get("/api/v1/vehicles")).andExpect(status().isOk());
        send(dispatcher, get("/api/v1/vehicles/" + vehicleId)).andExpect(status().isOk());
        send(dispatcher, post("/api/v1/vehicles"), """
                {"vehicleNumber":"VEHM-4","vehicleType":"Van","capacity":500,
                 "registrationNumber":"REG-4","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isForbidden());
        send(dispatcher, put("/api/v1/vehicles/" + vehicleId), """
                {"vehicleNumber":"VEHM-1","vehicleType":"Van","capacity":500,
                 "registrationNumber":"REG-1B","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isForbidden());
        send(dispatcher, delete("/api/v1/vehicles/" + secondId))
                .andExpect(status().isForbidden());

        send(admin, delete("/api/v1/vehicles/" + secondId))
                .andExpect(status().isNoContent());
        send(admin, get("/api/v1/vehicles/" + secondId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        send(admin, delete("/api/v1/vehicles/999999")).andExpect(status().isNotFound());
    }

    @Test
    void vehicleTenantIsolation() throws Exception {
        String admin = register("Veha", "veha");
        String otherAdmin = register("Vehb", "vehb");
        long vehicleId = createVehicle(admin, "SHARED-V1", "SHARED-R1");
        String nextYear = LocalDate.now().plusYears(1).toString();

        send(otherAdmin, get("/api/v1/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(otherAdmin, get("/api/v1/vehicles/" + vehicleId))
                .andExpect(status().isNotFound());
        send(otherAdmin, put("/api/v1/vehicles/" + vehicleId), """
                {"vehicleNumber":"SHARED-V1","vehicleType":"Van","capacity":500,
                 "registrationNumber":"SHARED-R1","insuranceExpiryDate":"%s"}"""
                .formatted(nextYear))
                .andExpect(status().isNotFound());
        send(otherAdmin, delete("/api/v1/vehicles/" + vehicleId))
                .andExpect(status().isNotFound());
        // Vehicle and registration numbers are only unique within a company.
        createVehicle(otherAdmin, "SHARED-V1", "SHARED-R1");
        send(admin, get("/api/v1/vehicles/" + vehicleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void dashboardsReflectCompanyDataAndRoles() throws Exception {
        String admin = register("Dashn", "dashn");
        String otherAdmin = register("Dasho", "dasho");
        long driverId = createDriver(admin, "DASHN-1", "+14155550231");
        createVehicle(admin, "DASHN-V1", "DASHN-R1");

        JsonNode dashboard = body(send(admin, get("/api/v1/dashboard/admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalShipments").value(0))
                .andExpect(jsonPath("$.activeShipments").value(0))
                .andExpect(jsonPath("$.deliveredShipments").value(0))
                .andExpect(jsonPath("$.cancelledShipments").value(0))
                .andExpect(jsonPath("$.totalDrivers").value(1))
                .andExpect(jsonPath("$.totalVehicles").value(1))
                .andExpect(jsonPath("$.pendingPaymentCount").value(0)));
        assertEquals(0.0, dashboard.get("totalRevenue").asDouble(), 0.001);
        assertEquals(0.0, dashboard.get("pendingPaymentAmount").asDouble(), 0.001);
        // Counts are scoped to the caller's company.
        send(otherAdmin, get("/api/v1/dashboard/admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDrivers").value(0))
                .andExpect(jsonPath("$.totalVehicles").value(0));

        send(admin, get("/api/v1/dashboard/dispatcher"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.todaysShipments").value(0))
                .andExpect(jsonPath("$.assignedShipments").value(0))
                .andExpect(jsonPath("$.inTransitShipments").value(0))
                .andExpect(jsonPath("$.delayedDeliveries").value(0));

        String dispatcher = dispatcherToken(admin, "dashn");
        send(dispatcher, get("/api/v1/dashboard/dispatcher")).andExpect(status().isOk());
        send(dispatcher, get("/api/v1/dashboard/admin")).andExpect(status().isForbidden());

        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"driver@dashn.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isCreated());
        String driver = jwtService.generateToken("driver@dashn.test");
        send(driver, get("/api/v1/dashboard/admin")).andExpect(status().isForbidden());
        send(driver, get("/api/v1/dashboard/dispatcher")).andExpect(status().isForbidden());
    }

    @Test
    void dispatchAvailabilityAndMap() throws Exception {
        String admin = register("Dispo", "dispo");
        String otherAdmin = register("Dispp", "dispp");

        long driverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"DISPO-1","firstName":"Aaron","lastName":"Soon",
                 "phoneNumber":"+14155550241","licenseNumber":"LIC-1",
                 "licenseExpiryDate":"%s"}"""
                .formatted(LocalDate.now().plusDays(10)))
                .andExpect(status().isCreated()));
        long retiredId = createDriver(admin, "DISPO-2", "+14155550242");
        send(admin, delete("/api/v1/drivers/" + retiredId))
                .andExpect(status().isNoContent());
        id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"DISPO-V1","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"DISPO-R1","insuranceExpiryDate":"%s"}"""
                .formatted(LocalDate.now().minusDays(2)))
                .andExpect(status().isCreated()));

        // Only active drivers are listed; expiry state drives availability.
        send(admin, get("/api/v1/dispatch/availability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.drivers.length()").value(1))
                .andExpect(jsonPath("$.drivers[0].name").value("Aaron Soon"))
                .andExpect(jsonPath("$.drivers[0].available").value(true))
                .andExpect(jsonPath("$.drivers[0].expiryAlert").value("EXPIRING_SOON"))
                .andExpect(jsonPath("$.vehicles.length()").value(1))
                .andExpect(jsonPath("$.vehicles[0].vehicleNumber").value("DISPO-V1"))
                .andExpect(jsonPath("$.vehicles[0].available").value(false))
                .andExpect(jsonPath("$.vehicles[0].expiryAlert").value("EXPIRED"));
        send(otherAdmin, get("/api/v1/dispatch/availability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.drivers.length()").value(0))
                .andExpect(jsonPath("$.vehicles.length()").value(0));

        send(admin, get("/api/v1/dispatch/map"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").isNotEmpty())
                .andExpect(jsonPath("$.shipments.length()").value(0));

        String dispatcher = dispatcherToken(admin, "dispo");
        send(dispatcher, get("/api/v1/dispatch/availability")).andExpect(status().isOk());
        send(dispatcher, get("/api/v1/dispatch/map")).andExpect(status().isOk());

        send(admin, post("/api/v1/users"), """
                {"firstName":"Aaron","lastName":"Soon","email":"driver@dispo.test",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverId))
                .andExpect(status().isCreated());
        String driver = jwtService.generateToken("driver@dispo.test");
        send(driver, get("/api/v1/dispatch/availability"))
                .andExpect(status().isForbidden());
        send(driver, get("/api/v1/dispatch/map")).andExpect(status().isForbidden());
    }

    private String register(String name, String slug) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content("""
                                {"companyName":"%1$s","companyEmail":"office@%2$s.test",
                                 "companyPhone":"+123456789","address":"Main Road",
                                 "firstName":"Ada","lastName":"Admin",
                                 "email":"admin@%2$s.test","password":"password123"}"""
                                .formatted(name, slug)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private String dispatcherToken(String admin, String slug) throws Exception {
        send(admin, post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Dispatcher",
                 "email":"dispatcher@%s.test","password":"password123",
                 "role":"DISPATCHER"}""".formatted(slug))
                .andExpect(status().isCreated());
        return jwtService.generateToken("dispatcher@" + slug + ".test");
    }

    private long createDriver(String admin, String driverCode, String phoneNumber)
            throws Exception {
        return id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"%s","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"LIC-%s","licenseExpiryDate":"%s"}"""
                .formatted(driverCode, phoneNumber, driverCode,
                        LocalDate.now().plusYears(1)))
                .andExpect(status().isCreated()));
    }

    private long createVehicle(String admin, String vehicleNumber, String registrationNumber)
            throws Exception {
        return id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"%s","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"%s","insuranceExpiryDate":"%s"}"""
                .formatted(vehicleNumber, registrationNumber,
                        LocalDate.now().plusYears(1)))
                .andExpect(status().isCreated()));
    }

    private ResultActions uploadLogo(String token, MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart("/api/v1/company/logo")
                .file(file)
                .header("Authorization", "Bearer " + token));
    }

    private String inboxCode(String recipient) {
        return otpChallengeService.localInbox(recipient).getFirst().code();
    }

    private String wrongCode(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request,
                               String content) throws Exception {
        return send(token, request.contentType("application/json").content(content));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long id(ResultActions result) throws Exception {
        return body(result.andExpect(status().is2xxSuccessful())).get("id").asLong();
    }
}
