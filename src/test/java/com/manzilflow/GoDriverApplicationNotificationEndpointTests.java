package com.manzilflow;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.ondemand.entity.GoFareRule;
import com.manzilflow.ondemand.repository.GoFareRuleRepository;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The local profile keeps a readable copy of each code, which stands in for the SMS.
@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:godriverapp;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true",
        "app.otp.store-plain-text=true"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class GoDriverApplicationNotificationEndpointTests {

    private static final String OWNER = "+919800000000";
    private static final String APPLY = "/api/v1/go/driver-apply";
    private static final String PLATFORM = "/api/v1/platform/go/driver-applications";
    private static final String[] DOC_TYPES = {"LICENSE", "RC", "ID_PROOF", "SELFIE", "VEHICLE"};
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    private static final AtomicInteger SEQ = new AtomicInteger();

    private static String platformToken;

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private GoFareRuleRepository fareRules;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    private record Applicant(String token, long id, String email, String phone, long driverId) {}

    private record CustomerAccount(String token, String phone) {}

    // ---------- applicant registration / login / profile ----------

    @Test
    void registerLoginDuplicatesAndTokenRotation() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "applicant" + n + "@go.test";
        String phone = "+9197%08d".formatted(n);

        JsonNode session = body(anonymous(post(APPLY + "/register"), """
                {"fullName":"Asha Rider","email":"%s","phoneNumber":"%s","password":"password123"}"""
                .formatted(email, phone)).andExpect(status().isCreated()));
        String token = session.get("token").asText();
        assertFalse(token.isBlank());
        JsonNode application = session.get("application");
        assertEquals("DRAFT", application.get("status").asText());
        assertEquals(email, application.get("email").asText());
        List<String> missing = texts(application.get("missing"));
        assertTrue(missing.contains("city"), missing.toString());
        assertTrue(missing.contains("document selfie"), missing.toString());
        assertEquals(0, application.get("documents").size());

        // The application token is the only credential for the applicant routes.
        mockMvc.perform(get(APPLY + "/me")).andExpect(status().isUnauthorized());
        appSend("not-a-real-token", get(APPLY + "/me")).andExpect(status().isUnauthorized());
        appSend(token, get(APPLY + "/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        // Duplicate email (any case) and duplicate phone are conflicts.
        anonymous(post(APPLY + "/register"), """
                {"fullName":"Copy Cat","email":"%s","phoneNumber":"+919700009999","password":"password123"}"""
                .formatted(email.toUpperCase())).andExpect(status().isConflict());
        anonymous(post(APPLY + "/register"), """
                {"fullName":"Copy Cat","email":"other%d@go.test","phoneNumber":"%s","password":"password123"}"""
                .formatted(n, phone)).andExpect(status().isConflict());

        // Bean validation on the register payload.
        anonymous(post(APPLY + "/register"), """
                {"fullName":"Bad Email","email":"not-an-email","phoneNumber":"+919700008888","password":"password123"}""")
                .andExpect(status().isBadRequest());
        anonymous(post(APPLY + "/register"), """
                {"fullName":"Short Pass","email":"short%d@go.test","phoneNumber":"+919700008887","password":"short"}"""
                .formatted(n)).andExpect(status().isBadRequest());
        anonymous(post(APPLY + "/register"), """
                {"fullName":"Short Phone","email":"phone%d@go.test","phoneNumber":"12345","password":"password123"}"""
                .formatted(n)).andExpect(status().isBadRequest());

        // Login rejects a wrong password and an unknown email alike.
        anonymous(post(APPLY + "/login"),
                "{\"email\":\"%s\",\"password\":\"wrong-password\"}".formatted(email))
                .andExpect(status().isUnauthorized());
        anonymous(post(APPLY + "/login"),
                "{\"email\":\"nobody%d@go.test\",\"password\":\"password123\"}".formatted(n))
                .andExpect(status().isUnauthorized());

        // A fresh login rotates the application token and kills the old one.
        String rotated = body(anonymous(post(APPLY + "/login"),
                "{\"email\":\"%s\",\"password\":\"password123\"}".formatted(email))
                .andExpect(status().isOk())).get("token").asText();
        assertNotEquals(token, rotated);
        appSend(token, get(APPLY + "/me")).andExpect(status().isUnauthorized());
        appSend(rotated, get(APPLY + "/me")).andExpect(status().isOk());
    }

    @Test
    void updateDetailsValidation() throws Exception {
        Applicant applicant = registerApplicant();

        mockMvc.perform(put(APPLY + "/me").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        appSend("not-a-real-token", put(APPLY + "/me"), "{}")
                .andExpect(status().isUnauthorized());

        // Vehicle type and number are normalised to upper case.
        appSend(applicant.token(), put(APPLY + "/me"), """
                {"city":"Pune","vehicleType":"bike","vehicleNumber":"mh12ab1234"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Pune"))
                .andExpect(jsonPath("$.vehicleType").value("BIKE"))
                .andExpect(jsonPath("$.vehicleNumber").value("MH12AB1234"));

        appSend(applicant.token(), put(APPLY + "/me"), "{\"vehicleType\":\"CAR\"}")
                .andExpect(status().isBadRequest());
        appSend(applicant.token(), put(APPLY + "/me"),
                "{\"dateOfBirth\":\"%s\"}".formatted(LocalDate.now().minusYears(10)))
                .andExpect(status().isBadRequest());
        appSend(applicant.token(), put(APPLY + "/me"),
                "{\"licenseExpiry\":\"%s\"}".formatted(LocalDate.now().minusDays(1)))
                .andExpect(status().isBadRequest());
        appSend(applicant.token(), put(APPLY + "/me"),
                "{\"city\":\"%s\"}".formatted("x".repeat(81)))
                .andExpect(status().isBadRequest());

        // The rejected updates above changed nothing.
        appSend(applicant.token(), get(APPLY + "/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleType").value("BIKE"))
                .andExpect(jsonPath("$.dateOfBirth").isEmpty());
    }

    @Test
    void documentUploadValidationAndReplacement() throws Exception {
        Applicant applicant = registerApplicant();
        String documents = APPLY + "/me/documents/";

        upload(null, "LICENSE", png("licence.png")).andExpect(status().isUnauthorized());
        upload("not-a-real-token", "LICENSE", png("licence.png"))
                .andExpect(status().isUnauthorized());
        upload(applicant.token(), "PASSPORT", png("passport.png"))
                .andExpect(status().isBadRequest());
        upload(applicant.token(), "LICENSE",
                new MockMultipartFile("file", "licence.txt", "text/plain", PNG))
                .andExpect(status().isBadRequest());
        // A .png name over non-PNG bytes fails the signature check.
        upload(applicant.token(), "LICENSE",
                new MockMultipartFile("file", "licence.png", "image/png",
                        "not really a png".getBytes()))
                .andExpect(status().isBadRequest());
        upload(applicant.token(), "LICENSE",
                new MockMultipartFile("file", "licence.png", "image/png", new byte[0]))
                .andExpect(status().isBadRequest());
        // No file part at all.
        mockMvc.perform(multipart(documents + "LICENSE")
                        .header("X-Application-Token", applicant.token()))
                .andExpect(status().isBadRequest());
        // Over the 10 MB validator limit.
        byte[] oversized = new byte[10_485_761];
        System.arraycopy(PNG, 0, oversized, 0, PNG.length);
        upload(applicant.token(), "LICENSE",
                new MockMultipartFile("file", "big.png", "image/png", oversized))
                .andExpect(status().isBadRequest());

        JsonNode after = body(upload(applicant.token(), "LICENSE", png("licence.png"))
                .andExpect(status().isOk()));
        assertEquals(1, after.get("documents").size());
        assertEquals("LICENSE", after.get("documents").get(0).get("type").asText());
        assertEquals("image/png", after.get("documents").get(0).get("contentType").asText());

        // Re-uploading a type replaces it; the type segment is case-insensitive.
        JsonNode replaced = body(upload(applicant.token(), "license", png("licence-v2.png"))
                .andExpect(status().isOk()));
        assertEquals(1, replaced.get("documents").size());
        assertEquals("licence-v2.png",
                replaced.get("documents").get(0).get("originalName").asText());
        upload(applicant.token(), "rc", png("rc.png")).andExpect(status().isOk())
                .andExpect(jsonPath("$.documents.length()").value(2));
    }

    @Test
    void submitIncompleteThenCompleteAndLocksEditing() throws Exception {
        Applicant applicant = registerApplicant();

        appSend(applicant.token(), post(APPLY + "/me/submit"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.containsString("Please complete:")));
        mockMvc.perform(post(APPLY + "/me/submit")).andExpect(status().isUnauthorized());

        completeDetails(applicant);
        // Details alone are not enough: every document type is required.
        appSend(applicant.token(), post(APPLY + "/me/submit"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.containsString("document")));
        for (int i = 0; i < DOC_TYPES.length - 1; i++) {
            upload(applicant.token(), DOC_TYPES[i], png(DOC_TYPES[i].toLowerCase() + ".png"))
                    .andExpect(status().isOk());
        }
        appSend(applicant.token(), post(APPLY + "/me/submit"))
                .andExpect(status().isBadRequest());
        upload(applicant.token(), DOC_TYPES[DOC_TYPES.length - 1], png("vehicle.png"))
                .andExpect(status().isOk());

        appSend(applicant.token(), post(APPLY + "/me/submit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.missing.length()").value(0));

        // A submitted application is locked until a reviewer sends it back.
        appSend(applicant.token(), post(APPLY + "/me/submit"))
                .andExpect(status().isConflict());
        appSend(applicant.token(), put(APPLY + "/me"), "{\"city\":\"Mumbai\"}")
                .andExpect(status().isConflict());
        upload(applicant.token(), "LICENSE", png("licence.png"))
                .andExpect(status().isConflict());
    }

    // ---------- platform review ----------

    @Test
    void platformListGetAndDocumentDownloadIsolation() throws Exception {
        Applicant submitted = submittedApplicant();
        Applicant draft = registerApplicant();
        String admin = platform();
        String companyAdmin = companyAdmin();

        mockMvc.perform(get(PLATFORM)).andExpect(status().isUnauthorized());
        send(companyAdmin, get(PLATFORM)).andExpect(status().isForbidden());
        send(companyAdmin, get(PLATFORM + "/" + submitted.id()))
                .andExpect(status().isForbidden());
        send(companyAdmin, get(PLATFORM + "/" + submitted.id() + "/documents/LICENSE"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(PLATFORM + "/" + submitted.id() + "/documents/LICENSE"))
                .andExpect(status().isUnauthorized());

        JsonNode all = body(send(admin, get(PLATFORM)).andExpect(status().isOk()));
        assertTrue(idsIn(all).contains(submitted.id()));
        assertTrue(idsIn(all).contains(draft.id()));
        JsonNode submittedOnly = body(send(admin,
                get(PLATFORM).param("status", "SUBMITTED")).andExpect(status().isOk()));
        assertTrue(idsIn(submittedOnly).contains(submitted.id()));
        assertFalse(idsIn(submittedOnly).contains(draft.id()));
        JsonNode draftsOnly = body(send(admin,
                get(PLATFORM).param("status", "draft")).andExpect(status().isOk()));
        assertTrue(idsIn(draftsOnly).contains(draft.id()));
        assertFalse(idsIn(draftsOnly).contains(submitted.id()));
        send(admin, get(PLATFORM).param("status", "BOGUS"))
                .andExpect(status().isBadRequest());

        send(admin, get(PLATFORM + "/" + submitted.id())).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(submitted.email()))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.documents.length()").value(5));
        send(admin, get(PLATFORM + "/999999999")).andExpect(status().isNotFound());

        byte[] downloaded = send(admin,
                get(PLATFORM + "/" + submitted.id() + "/documents/LICENSE"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Content-Disposition", "inline"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PNG, downloaded);
        // A document the applicant never uploaded, and an unknown type, are 404s.
        send(admin, get(PLATFORM + "/" + draft.id() + "/documents/LICENSE"))
                .andExpect(status().isNotFound());
        send(admin, get(PLATFORM + "/" + submitted.id() + "/documents/PASSPORT"))
                .andExpect(status().isNotFound());
        send(admin, get(PLATFORM + "/999999999/documents/LICENSE"))
                .andExpect(status().isNotFound());
    }

    @Test
    void approveCreatesDriverAndBlocksFurtherReview() throws Exception {
        Applicant submitted = submittedApplicant();
        String admin = platform();
        String url = PLATFORM + "/" + submitted.id();

        mockMvc.perform(post(url + "/approve")).andExpect(status().isUnauthorized());
        send(companyAdmin(), post(url + "/approve")).andExpect(status().isForbidden());

        JsonNode approved = body(send(admin, post(url + "/approve"))
                .andExpect(status().isOk()));
        assertEquals("APPROVED", approved.get("status").asText());
        assertFalse(approved.get("driverId").isNull());
        assertFalse(approved.get("reviewedAt").isNull());

        send(admin, post(url + "/approve")).andExpect(status().isConflict());
        send(admin, post(url + "/reject"), "{\"note\":\"too late\"}")
                .andExpect(status().isConflict());
        send(admin, post(url + "/request-changes"), "{\"note\":\"too late\"}")
                .andExpect(status().isConflict());

        appSend(submitted.token(), get(APPLY + "/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        appSend(submitted.token(), put(APPLY + "/me"), "{\"city\":\"Mumbai\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void rejectFlow() throws Exception {
        Applicant submitted = submittedApplicant();
        String admin = platform();
        String url = PLATFORM + "/" + submitted.id();

        send(admin, post(url + "/reject"), "{}").andExpect(status().isBadRequest());
        send(admin, post(url + "/reject"), "{\"note\":\"  \"}")
                .andExpect(status().isBadRequest());
        send(companyAdmin(), post(url + "/reject"), "{\"note\":\"no\"}")
                .andExpect(status().isForbidden());

        send(admin, post(url + "/reject"), "{\"note\":\"Licence photo is unreadable\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewNote").value("Licence photo is unreadable"));

        send(admin, post(url + "/reject"), "{\"note\":\"again\"}")
                .andExpect(status().isConflict());
        send(admin, post(url + "/approve")).andExpect(status().isConflict());
        send(admin, post(url + "/suspend")).andExpect(status().isConflict());
        appSend(submitted.token(), put(APPLY + "/me"), "{\"city\":\"Mumbai\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void requestChangesResubmitApprove() throws Exception {
        Applicant submitted = submittedApplicant();
        String admin = platform();
        String url = PLATFORM + "/" + submitted.id();

        send(admin, post(url + "/request-changes"), "{}")
                .andExpect(status().isBadRequest());
        send(admin, post(url + "/request-changes"),
                "{\"note\":\"Vehicle number does not match the RC\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEEDS_CHANGES"))
                .andExpect(jsonPath("$.reviewNote")
                        .value("Vehicle number does not match the RC"));
        // Not reviewable again until the applicant resubmits.
        send(admin, post(url + "/approve")).andExpect(status().isConflict());
        send(admin, post(url + "/reject"), "{\"note\":\"no\"}")
                .andExpect(status().isConflict());

        // NEEDS_CHANGES reopens editing and resubmission clears the note.
        appSend(submitted.token(), put(APPLY + "/me"),
                "{\"vehicleNumber\":\"MH12XY9876\"}").andExpect(status().isOk());
        appSend(submitted.token(), post(APPLY + "/me/submit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.reviewNote").isEmpty());
        send(admin, post(url + "/approve")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void suspendReactivateLifecycle() throws Exception {
        Applicant approved = approvedApplicant();
        String admin = platform();
        String url = PLATFORM + "/" + approved.id();

        send(companyAdmin(), post(url + "/suspend")).andExpect(status().isForbidden());
        mockMvc.perform(post(url + "/suspend")).andExpect(status().isUnauthorized());
        // An approved (not suspended) driver cannot be reactivated.
        send(admin, post(url + "/reactivate")).andExpect(status().isConflict());

        send(admin, post(url + "/suspend")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        send(admin, post(url + "/suspend")).andExpect(status().isConflict());
        send(admin, post(url + "/approve")).andExpect(status().isConflict());
        appSend(approved.token(), get(APPLY + "/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        send(admin, post(url + "/reactivate")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        send(admin, post(url + "/reactivate")).andExpect(status().isConflict());
    }

    @Test
    void reviewStateViolationsOnDraftAndUnknownIds() throws Exception {
        Applicant draft = registerApplicant();
        String admin = platform();
        String url = PLATFORM + "/" + draft.id();

        // Only SUBMITTED applications can be reviewed; only APPROVED suspended.
        send(admin, post(url + "/approve")).andExpect(status().isConflict());
        send(admin, post(url + "/reject"), "{\"note\":\"early\"}")
                .andExpect(status().isConflict());
        send(admin, post(url + "/request-changes"), "{\"note\":\"early\"}")
                .andExpect(status().isConflict());
        send(admin, post(url + "/suspend")).andExpect(status().isConflict());
        send(admin, post(url + "/reactivate")).andExpect(status().isConflict());

        String unknown = PLATFORM + "/999999999";
        send(admin, post(unknown + "/approve")).andExpect(status().isNotFound());
        send(admin, post(unknown + "/reject"), "{\"note\":\"x\"}")
                .andExpect(status().isNotFound());
        send(admin, post(unknown + "/request-changes"), "{\"note\":\"x\"}")
                .andExpect(status().isNotFound());
        send(admin, post(unknown + "/suspend")).andExpect(status().isNotFound());
        send(admin, post(unknown + "/reactivate")).andExpect(status().isNotFound());
    }

    @Test
    void driverPhotoOnlyForOwningCustomer() throws Exception {
        Applicant approved = approvedApplicant();
        seedBikeFare();
        CustomerAccount owner = customer();
        CustomerAccount stranger = customer();

        long orderId = body(send(owner.token(), post("/api/v1/go/orders"), """
                {"vehicleType":"BIKE","pickupAddress":"FC Road","pickupLat":18.52,
                 "pickupLng":73.85,"dropAddress":"Hinjewadi","dropLat":18.59,
                 "dropLng":73.74,"receiverName":"Rita","receiverPhone":"+919800001111"}""")
                .andExpect(status().isCreated())).get("id").asLong();
        String photo = "/api/v1/go/orders/" + orderId + "/driver-photo";

        // No driver assigned yet, so there is no photo to show.
        send(owner.token(), get(photo)).andExpect(status().isNotFound());
        send(platform(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":%d}".formatted(approved.driverId()))
                .andExpect(status().isOk());

        byte[] selfie = send(owner.token(), get(photo)).andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PNG, selfie);

        // Another customer, a company admin and an anonymous caller get nothing.
        send(stranger.token(), get(photo)).andExpect(status().isNotFound());
        send(companyAdmin(), get(photo)).andExpect(status().isForbidden());
        mockMvc.perform(get(photo)).andExpect(status().isUnauthorized());
        send(owner.token(), get("/api/v1/go/orders/999999999/driver-photo"))
                .andExpect(status().isNotFound());
    }

    // ---------- in-app notifications ----------

    @Test
    void notificationListUnreadAndMarkRead() throws Exception {
        String dispatcher = dispatcher(companyAdmin());

        JsonNode list = notifications(dispatcher);
        assertEquals(1, list.size());
        assertEquals("Welcome to the team", list.get(0).get("title").asText());
        assertTrue(list.get(0).get("readAt").isNull());
        long id = list.get(0).get("id").asLong();
        assertEquals(1, unread(dispatcher));

        JsonNode read = body(send(dispatcher, patch("/api/v1/notifications/" + id + "/read"))
                .andExpect(status().isOk()));
        assertFalse(read.get("readAt").isNull());
        assertEquals(0, unread(dispatcher));

        // Marking read again is a no-op that keeps the first read time.
        JsonNode readAgain = body(send(dispatcher,
                patch("/api/v1/notifications/" + id + "/read")).andExpect(status().isOk()));
        assertTrue(readAgain.get("readAt").asText().startsWith(
                read.get("readAt").asText().substring(0, 19)));
        assertEquals(0, unread(dispatcher));

        send(dispatcher, patch("/api/v1/notifications/999999999/read"))
                .andExpect(status().isNotFound());
    }

    @Test
    void notificationIsolationBetweenUsers() throws Exception {
        String first = dispatcher(companyAdmin());
        String second = dispatcher(companyAdmin());
        long firstId = notifications(first).get(0).get("id").asLong();
        long secondId = notifications(second).get(0).get("id").asLong();
        assertNotEquals(firstId, secondId);
        assertFalse(idsIn(notifications(first)).contains(secondId));

        // Another user's notification is invisible, not merely forbidden.
        send(first, patch("/api/v1/notifications/" + secondId + "/read"))
                .andExpect(status().isNotFound());
        assertEquals(1, unread(second));

        send(first, post("/api/v1/notifications/read-all")).andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1));
        assertEquals(0, unread(first));
        assertEquals(1, unread(second));
    }

    @Test
    void notificationReadAllIdempotent() throws Exception {
        String admin = companyAdmin();
        String dispatcher = dispatcher(admin);
        assertEquals(1, unread(dispatcher));

        // A new shipment notifies the company's staff, dispatcher included.
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Cee","customerPhone":"+919800002222",
                 "pickupAddress":"A","deliveryAddress":"B","weight":5}""")
                .andExpect(status().isCreated());
        assertEquals(2, unread(dispatcher));
        assertEquals(2, notifications(dispatcher).size());

        send(dispatcher, post("/api/v1/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(2));
        assertEquals(0, unread(dispatcher));
        for (JsonNode notification : notifications(dispatcher)) {
            assertFalse(notification.get("readAt").isNull());
        }

        send(dispatcher, post("/api/v1/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(0));
        assertEquals(0, unread(dispatcher));
    }

    @Test
    void customerNotificationsAndRoleGuards() throws Exception {
        // Anonymous callers and the platform owner have no notification inbox.
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/unread-count"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/v1/notifications/1/read"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/read-all"))
                .andExpect(status().isUnauthorized());
        send(platform(), get("/api/v1/notifications")).andExpect(status().isForbidden());
        send(platform(), get("/api/v1/notifications/unread-count"))
                .andExpect(status().isForbidden());

        CustomerAccount customer = customer();
        CustomerAccount stranger = customer();
        assertEquals(0, notifications(customer.token()).size());
        assertEquals(0, unread(customer.token()));
        send(customer.token(), post("/api/v1/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(0));

        // A shipment booked for the customer's phone lands in their inbox.
        send(companyAdmin(), post("/api/v1/shipments"), """
                {"customerName":"Cee","customerPhone":"%s",
                 "pickupAddress":"A","deliveryAddress":"B","weight":5}"""
                .formatted(customer.phone())).andExpect(status().isCreated());
        JsonNode list = notifications(customer.token());
        assertEquals(1, list.size());
        assertEquals("Shipment created", list.get(0).get("title").asText());
        assertEquals(1, unread(customer.token()));
        assertEquals(0, notifications(stranger.token()).size());

        long id = list.get(0).get("id").asLong();
        send(stranger.token(), patch("/api/v1/notifications/" + id + "/read"))
                .andExpect(status().isNotFound());
        send(customer.token(), patch("/api/v1/notifications/" + id + "/read"))
                .andExpect(status().isOk());
        assertEquals(0, unread(customer.token()));
    }

    // ---------- fixtures ----------

    private Applicant registerApplicant() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "applicant" + n + "@go.test";
        String phone = "+9197%08d".formatted(n);
        JsonNode session = body(anonymous(post(APPLY + "/register"), """
                {"fullName":"Asha Rider","email":"%s","phoneNumber":"%s","password":"password123"}"""
                .formatted(email, phone)).andExpect(status().isCreated()));
        return new Applicant(session.get("token").asText(),
                session.get("application").get("id").asLong(), email, phone, 0);
    }

    private void completeDetails(Applicant applicant) throws Exception {
        appSend(applicant.token(), put(APPLY + "/me"), """
                {"city":"Pune","dateOfBirth":"1995-01-15","vehicleType":"BIKE",
                 "vehicleNumber":"MH12AB%04d","vehicleModel":"Activa",
                 "licenseNumber":"MH12-2020-001","licenseExpiry":"%s",
                 "idProofType":"AADHAAR","idProofNumber":"1234-5678-9012",
                 "payoutUpi":"asha@okbank"}"""
                .formatted((int) (applicant.id() % 10000), LocalDate.now().plusYears(2)))
                .andExpect(status().isOk());
    }

    private Applicant submittedApplicant() throws Exception {
        Applicant applicant = registerApplicant();
        completeDetails(applicant);
        for (String type : DOC_TYPES) {
            upload(applicant.token(), type, png(type.toLowerCase() + ".png"))
                    .andExpect(status().isOk());
        }
        appSend(applicant.token(), post(APPLY + "/me/submit")).andExpect(status().isOk());
        return applicant;
    }

    private Applicant approvedApplicant() throws Exception {
        Applicant submitted = submittedApplicant();
        JsonNode approved = body(send(platform(),
                post(PLATFORM + "/" + submitted.id() + "/approve"))
                .andExpect(status().isOk()));
        return new Applicant(submitted.token(), submitted.id(), submitted.email(),
                submitted.phone(), approved.get("driverId").asLong());
    }

    private String platform() throws Exception {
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

    private String companyAdmin() throws Exception {
        int n = SEQ.incrementAndGet();
        return body(anonymous(post("/api/v1/auth/register"), """
                {"companyName":"GoCo %d","companyEmail":"office%d@goco.test",
                 "companyPhone":"+123456789","address":"Main Road","firstName":"Gia",
                 "lastName":"Admin","email":"admin%d@goco.test","password":"password123"}"""
                .formatted(n, n, n)).andExpect(status().isCreated()))
                .get("accessToken").asText();
    }

    /** Creating a user seeds their inbox with a welcome notification. */
    private String dispatcher(String adminToken) throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "dispatcher" + n + "@goco.test";
        send(adminToken, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Dispatcher","email":"%s",
                 "password":"password123","role":"DISPATCHER"}""".formatted(email))
                .andExpect(status().isCreated());
        return jwtService.generateToken(email);
    }

    private CustomerAccount customer() throws Exception {
        int n = SEQ.incrementAndGet();
        String phone = "+9196%08d".formatted(n);
        anonymous(post("/api/v1/customer/auth/register"),
                "{\"phoneNumber\":\"%s\",\"password\":\"password123\"}".formatted(phone))
                .andExpect(status().isCreated());
        String code = otpChallengeService.localInbox(phone).getFirst().code();
        String token = body(anonymous(post("/api/v1/customer/auth/verify-phone"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(phone, code))
                .andExpect(status().isOk())).get("accessToken").asText();
        return new CustomerAccount(token, phone);
    }

    /** Fare rules normally arrive by Flyway, which does not run on H2. */
    private void seedBikeFare() {
        if (!fareRules.existsById("BIKE")) {
            GoFareRule rule = new GoFareRule();
            rule.setVehicleType("BIKE");
            rule.setBaseFare(new java.math.BigDecimal("40"));
            rule.setPerKm(new java.math.BigDecimal("12"));
            rule.setMinFare(new java.math.BigDecimal("60"));
            fareRules.save(rule);
        }
    }

    // ---------- request helpers ----------

    private ResultActions anonymous(MockHttpServletRequestBuilder request, String content)
            throws Exception {
        return mockMvc.perform(request.contentType("application/json").content(content));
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

    private ResultActions appSend(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request.header("X-Application-Token", token));
    }

    private ResultActions appSend(String token, MockHttpServletRequestBuilder request,
                                  String content) throws Exception {
        return appSend(token, request.contentType("application/json").content(content));
    }

    private ResultActions upload(String token, String type, MockMultipartFile file)
            throws Exception {
        var request = multipart(APPLY + "/me/documents/" + type).file(file);
        if (token != null) {
            request.header("X-Application-Token", token);
        }
        return mockMvc.perform(request);
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    private JsonNode notifications(String token) throws Exception {
        return body(send(token, get("/api/v1/notifications")).andExpect(status().isOk()));
    }

    private long unread(String token) throws Exception {
        return body(send(token, get("/api/v1/notifications/unread-count"))
                .andExpect(status().isOk())).get("unreadCount").asLong();
    }

    private List<Long> idsIn(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode row : array) {
            ids.add(row.get("id").asLong());
        }
        return ids;
    }

    private List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode row : array) {
            values.add(row.asText());
        }
        return values;
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
