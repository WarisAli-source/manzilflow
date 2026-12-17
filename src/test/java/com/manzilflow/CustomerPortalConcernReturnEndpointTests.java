package com.manzilflow;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Endpoint coverage for the customer portal, shipment concerns (customer and
 * company sides, including attachments) and customer returns (customer,
 * company and driver sides).
 *
 * One-time codes are read back through {@link OtpChallengeService#localInbox},
 * the same local inbox the driver/platform tests use; the test properties
 * enable it. Plain-text OTP storage is left exactly as configured.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:customerportal;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class CustomerPortalConcernReturnEndpointTests {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01};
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

    // Its PostgreSQL upsert does not run on H2 (same as the driver tests).
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    // ------------------------------------------------------------------ auth

    @Test
    void registrationVerificationResendAndDuplicates() throws Exception {
        String phone = nextPhone();
        String email = "cust" + SEQ.incrementAndGet() + "@example.test";

        send(null, post("/api/v1/customer/auth/register"), registerJson(phone, email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());

        // Same phone, then same email under a different phone: both conflict.
        send(null, post("/api/v1/customer/auth/register"), registerJson(phone, "other@example.test"))
                .andExpect(status().isConflict());
        send(null, post("/api/v1/customer/auth/register"), registerJson(nextPhone(), email))
                .andExpect(status().isConflict());

        String code = code(phone, "CUSTOMER_PHONE_VERIFICATION");
        send(null, post("/api/v1/customer/auth/verify-phone"),
                phoneCodeJson(phone, wrongCode(code)))
                .andExpect(status().isBadRequest());

        // Immediate resend hits the cooldown; backdating last_sent_at lets it through.
        send(null, post("/api/v1/customer/auth/resend-verification"), phoneJson(phone))
                .andExpect(status().isConflict());
        jdbcTemplate.update("""
                update customer_phone_verifications set last_sent_at = ?
                where customer_id in (select id from customers where phone_number = ?)""",
                Timestamp.from(Instant.now().minusSeconds(120)), phone);
        send(null, post("/api/v1/customer/auth/resend-verification"), phoneJson(phone))
                .andExpect(status().isAccepted());

        String resentCode = code(phone, "CUSTOMER_PHONE_VERIFICATION");
        send(null, post("/api/v1/customer/auth/verify-phone"), phoneCodeJson(phone, resentCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // Already verified: resend conflicts, and the used code no longer verifies.
        send(null, post("/api/v1/customer/auth/resend-verification"), phoneJson(phone))
                .andExpect(status().isConflict());
        send(null, post("/api/v1/customer/auth/verify-phone"), phoneCodeJson(phone, resentCode))
                .andExpect(status().isNotFound());
    }

    @Test
    void loginOtpFlowWrongExpiredAndReusedCodes() throws Exception {
        Acct customer = customer();

        send(null, post("/api/v1/customer/auth/login"),
                loginJson(customer.phone(), "wrong-password"))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/customer/auth/login"),
                loginJson(nextPhone(), "password123"))
                .andExpect(status().isUnauthorized());

        send(null, post("/api/v1/customer/auth/login"),
                loginJson(customer.phone(), "password123"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.phoneNumber").value(customer.phone()))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        String code = code(customer.phone(), "CUSTOMER_LOGIN");
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(customer.phone(), wrongCode(code)))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(customer.phone(), code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
        // A consumed code cannot be replayed.
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(customer.phone(), code))
                .andExpect(status().isUnauthorized());

        // An unverified account cannot sign in even with the right password.
        String unverified = nextPhone();
        registerOnly(unverified);
        send(null, post("/api/v1/customer/auth/login"), loginJson(unverified, "password123"))
                .andExpect(status().isUnauthorized());

        // Expired login code is rejected.
        send(null, post("/api/v1/customer/auth/login"),
                loginJson(customer.phone(), "password123"))
                .andExpect(status().isAccepted());
        String expiring = code(customer.phone(), "CUSTOMER_LOGIN");
        jdbcTemplate.update("""
                update otp_challenges set expires_at = ?
                where recipient = ? and purpose = 'CUSTOMER_LOGIN'""",
                Timestamp.from(Instant.now().minusSeconds(60)), customer.phone());
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(customer.phone(), expiring))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordResetFlow() throws Exception {
        Acct customer = customer();

        // Unknown numbers get the same accepted response (no account leak).
        send(null, post("/api/v1/customer/auth/forgot-password"), phoneJson(nextPhone()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").isNotEmpty());
        send(null, post("/api/v1/customer/auth/forgot-password"), phoneJson(customer.phone()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").isNotEmpty());

        String token = code(customer.phone(), "CUSTOMER_PASSWORD_RESET");
        send(null, post("/api/v1/customer/auth/reset-password"),
                resetJson(customer.phone(), wrongCode(token), "newpassword123"))
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/customer/auth/reset-password"),
                resetJson(nextPhone(), token, "newpassword123"))
                .andExpect(status().isNotFound());
        send(null, post("/api/v1/customer/auth/reset-password"),
                resetJson(customer.phone(), token, "newpassword123"))
                .andExpect(status().isNoContent());
        // The reset code is single-use.
        send(null, post("/api/v1/customer/auth/reset-password"),
                resetJson(customer.phone(), token, "anotherpassword1"))
                .andExpect(status().isBadRequest());

        send(null, post("/api/v1/customer/auth/login"),
                loginJson(customer.phone(), "password123"))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/customer/auth/login"),
                loginJson(customer.phone(), "newpassword123"))
                .andExpect(status().isAccepted());
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(customer.phone(), code(customer.phone(), "CUSTOMER_LOGIN")))
                .andExpect(status().isOk());
    }

    @Test
    void customerAuthValidationEdges() throws Exception {
        // Non-E.164 phone, malformed email and a short password are all 400s.
        send(null, post("/api/v1/customer/auth/register"),
                registerJson("9876543210", "edge@example.test"))
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/customer/auth/register"),
                registerJson(nextPhone(), "not-an-email"))
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/customer/auth/register"), """
                {"phoneNumber":"%s","email":"short@example.test","password":"short"}"""
                .formatted(nextPhone()))
                .andExpect(status().isBadRequest());

        // Codes must be exactly six digits.
        send(null, post("/api/v1/customer/auth/verify-phone"),
                phoneCodeJson(nextPhone(), "12345"))
                .andExpect(status().isBadRequest());
        send(null, post("/api/v1/customer/auth/verify-login"),
                phoneCodeJson(nextPhone(), "123456"))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/customer/auth/resend-verification"), phoneJson(nextPhone()))
                .andExpect(status().isNotFound());
        send(null, post("/api/v1/customer/auth/login"),
                "{\"phoneNumber\":\"%s\",\"password\":\"\"}".formatted(nextPhone()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unauthenticatedAndWrongRoleAccess() throws Exception {
        Company company = company();
        Acct customer = customer();
        Crew crew = crew(company.token());

        for (String path : List.of(
                "/api/v1/customer/shipments", "/api/v1/customer/shipments/1",
                "/api/v1/customer/shipments/1/tracking", "/api/v1/customer/concerns",
                "/api/v1/customer/concerns/1", "/api/v1/customer/returns",
                "/api/v1/customer/returns/1", "/api/v1/customer/returns/1/locations",
                "/api/v1/concerns", "/api/v1/returns", "/api/v1/returns/1/locations",
                "/api/v1/driver/returns")) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        send(null, post("/api/v1/customer/shipments/link"), "{\"invitationToken\":\"x\"}")
                .andExpect(status().isUnauthorized());

        // A company token is not a customer token, and vice versa.
        send(company.token(), get("/api/v1/customer/shipments"))
                .andExpect(status().isForbidden());
        send(company.token(), get("/api/v1/customer/concerns"))
                .andExpect(status().isForbidden());
        send(company.token(), get("/api/v1/customer/returns"))
                .andExpect(status().isForbidden());
        send(company.token(), post("/api/v1/customer/shipments/link"),
                "{\"invitationToken\":\"x\"}")
                .andExpect(status().isForbidden());
        send(company.token(), post("/api/v1/customer/shipments/1/concerns"),
                "{\"category\":\"OTHER\",\"description\":\"hi\"}")
                .andExpect(status().isForbidden());
        send(company.token(), post("/api/v1/customer/shipments/1/returns"),
                "{\"reason\":\"OTHER\",\"description\":\"hi\"}")
                .andExpect(status().isForbidden());
        send(company.token(), get("/api/v1/driver/returns"))
                .andExpect(status().isForbidden());

        send(customer.token(), get("/api/v1/concerns")).andExpect(status().isForbidden());
        send(customer.token(), patch("/api/v1/concerns/1"), "{\"status\":\"CLOSED\"}")
                .andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/returns")).andExpect(status().isForbidden());
        send(customer.token(), patch("/api/v1/returns/1"), "{\"status\":\"APPROVED\"}")
                .andExpect(status().isForbidden());
        send(customer.token(), post("/api/v1/returns/1/assignment"),
                "{\"driverId\":1,\"vehicleId\":1,\"returnDestinationAddress\":\"Depot\"}")
                .andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/driver/returns"))
                .andExpect(status().isForbidden());

        // A driver token reaches neither the company queues nor the portal.
        send(crew.driverToken(), get("/api/v1/concerns")).andExpect(status().isForbidden());
        send(crew.driverToken(), get("/api/v1/returns")).andExpect(status().isForbidden());
        send(crew.driverToken(), get("/api/v1/customer/shipments"))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------- shipments

    @Test
    void linkShipmentByInvitationToken() throws Exception {
        Company company = company();
        String receiverPhone = nextPhone();
        long shipmentId = shipment(company.token(), receiverPhone);

        send(company.token(), post("/api/v1/shipments/" + shipmentId + "/customer-invitation"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkedAutomatically").value(false))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
        String token = code(receiverPhone, "SHIPMENT_INVITATION");

        // Another customer's account cannot claim an invitation issued to a
        // different phone number, and a made-up token is rejected too.
        Acct other = customer();
        send(other.token(), post("/api/v1/customer/shipments/link"),
                "{\"invitationToken\":\"%s\"}".formatted(token))
                .andExpect(status().isBadRequest());
        send(other.token(), post("/api/v1/customer/shipments/link"),
                "{\"invitationToken\":\"not-a-real-token\"}")
                .andExpect(status().isBadRequest());

        Acct receiver = customer(receiverPhone);
        send(receiver.token(), post("/api/v1/customer/shipments/link"),
                "{\"invitationToken\":\"%s\"}".formatted(token))
                .andExpect(status().isNoContent());
        assertTrue(containsId(body(send(receiver.token(), get("/api/v1/customer/shipments"))),
                shipmentId));
        // The invitation is single-use.
        send(receiver.token(), post("/api/v1/customer/shipments/link"),
                "{\"invitationToken\":\"%s\"}".formatted(token))
                .andExpect(status().isBadRequest());

        // Once the receiver has a verified account, new shipments link by phone
        // and inviting reports the automatic link instead of issuing a token.
        long secondId = shipment(company.token(), receiverPhone);
        send(company.token(), post("/api/v1/shipments/" + secondId + "/customer-invitation"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkedAutomatically").value(true));
        assertTrue(containsId(body(send(receiver.token(), get("/api/v1/customer/shipments"))),
                secondId));
    }

    @Test
    void customerShipmentListDetailTrackingAndIsolation() throws Exception {
        Company company = company();
        Acct owner = customer();
        Acct other = customer();
        long shipmentId = shipment(company.token(), owner.phone());

        JsonNode list = body(send(owner.token(), get("/api/v1/customer/shipments"))
                .andExpect(status().isOk()));
        assertTrue(containsId(list, shipmentId));
        assertFalse(containsId(body(send(other.token(), get("/api/v1/customer/shipments"))),
                shipmentId));

        send(owner.token(), get("/api/v1/customer/shipments/" + shipmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((int) shipmentId))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.shipmentNumber").isNotEmpty());
        send(owner.token(), get("/api/v1/customer/shipments/" + shipmentId + "/tracking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStatus").value("CREATED"))
                .andExpect(jsonPath("$.shipmentNumber").isNotEmpty())
                .andExpect(jsonPath("$.pickupLocation").value("10 Pickup Road"))
                .andExpect(jsonPath("$.deliveryLocation").value("25 Delivery Avenue"));

        send(other.token(), get("/api/v1/customer/shipments/" + shipmentId))
                .andExpect(status().isNotFound());
        send(other.token(), get("/api/v1/customer/shipments/" + shipmentId + "/tracking"))
                .andExpect(status().isNotFound());
        send(owner.token(), get("/api/v1/customer/shipments/999999999"))
                .andExpect(status().isNotFound());
        send(owner.token(), get("/api/v1/customer/shipments/999999999/tracking"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deliveryOtpResendRules() throws Exception {
        Company company = company();
        Acct owner = customer();
        Acct other = customer();
        Crew crew = crew(company.token());
        long shipmentId = shipment(company.token(), owner.phone());
        outForDelivery(company.token(), crew, shipmentId);

        send(owner.token(), get("/api/v1/customer/shipments/" + shipmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"))
                .andExpect(jsonPath("$.deliveryOtp").isNotEmpty())
                .andExpect(jsonPath("$.deliveryOtpExpiresAt").isNotEmpty());

        String resend = "/api/v1/customer/shipments/" + shipmentId + "/delivery-otp/resend";
        // The code was just sent, so an immediate resend hits the cooldown.
        send(owner.token(), post(resend)).andExpect(status().isBadRequest());
        // Another customer's shipment is indistinguishable from a missing one.
        send(other.token(), post(resend)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Shipment not found"));
        send(owner.token(),
                post("/api/v1/customer/shipments/999999999/delivery-otp/resend"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Shipment not found"));

        jdbcTemplate.update(
                "update shipment_delivery_otps set last_sent_at = ? where shipment_id = ?",
                Timestamp.from(Instant.now().minusSeconds(120)), shipmentId);
        send(owner.token(), post(resend)).andExpect(status().isAccepted());

        // A shipment that is not out for delivery has no code to resend.
        long createdId = shipment(company.token(), owner.phone());
        send(owner.token(),
                post("/api/v1/customer/shipments/" + createdId + "/delivery-otp/resend"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publicTrackingOmitsAddressesButCustomerTrackingKeepsThem() throws Exception {
        Company company = company();
        Acct owner = customer();
        long shipmentId = shipment(company.token(), owner.phone());
        JsonNode own = body(send(owner.token(),
                get("/api/v1/customer/shipments/" + shipmentId)));
        String number = own.get("shipmentNumber").asText();
        String token = own.get("publicTrackingToken").asText();

        // Sequential numbers are guessable, so public tracking needs the
        // unguessable token and still hides addresses.
        send(null, get("/api/v1/tracking/" + number))
                .andExpect(status().isNotFound());
        send(null, get("/api/v1/tracking/" + number).param("token", "guessed"))
                .andExpect(status().isNotFound());
        send(null, get("/api/v1/tracking/" + number).param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStatus").value("CREATED"))
                .andExpect(jsonPath("$.pickupLocation").isEmpty())
                .andExpect(jsonPath("$.deliveryLocation").isEmpty())
                .andExpect(jsonPath("$.latestLocation").isEmpty());
        // The owning customer still sees the full addresses.
        send(owner.token(), get("/api/v1/customer/shipments/" + shipmentId + "/tracking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickupLocation").value("10 Pickup Road"))
                .andExpect(jsonPath("$.deliveryLocation").value("25 Delivery Avenue"));
    }

    // --------------------------------------------------------------- concerns

    @Test
    void concernCreateListGetAndIsolation() throws Exception {
        Company company = company();
        Acct owner = customer();
        Acct other = customer();
        long shipmentId = shipment(company.token(), owner.phone());

        long concernId = id(send(owner.token(),
                post("/api/v1/customer/shipments/" + shipmentId + "/concerns"),
                "{\"category\":\"DAMAGE\",\"description\":\"Box arrived crushed\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shipmentId").value((int) shipmentId))
                .andExpect(jsonPath("$.category").value("DAMAGE"))
                .andExpect(jsonPath("$.status").value("OPEN")));

        send(owner.token(), post("/api/v1/customer/shipments/" + shipmentId + "/concerns"),
                "{\"category\":\"NOPE\",\"description\":\"bad category\"}")
                .andExpect(status().isBadRequest());
        send(owner.token(), post("/api/v1/customer/shipments/" + shipmentId + "/concerns"),
                "{\"category\":\"OTHER\",\"description\":\"  \"}")
                .andExpect(status().isBadRequest());
        // Another customer cannot raise a concern on this shipment.
        send(other.token(), post("/api/v1/customer/shipments/" + shipmentId + "/concerns"),
                "{\"category\":\"OTHER\",\"description\":\"not mine\"}")
                .andExpect(status().isNotFound());

        assertTrue(containsId(body(send(owner.token(), get("/api/v1/customer/concerns"))),
                concernId));
        assertFalse(containsId(body(send(other.token(), get("/api/v1/customer/concerns"))),
                concernId));
        send(owner.token(), get("/api/v1/customer/concerns/" + concernId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Box arrived crushed"));
        send(other.token(), get("/api/v1/customer/concerns/" + concernId))
                .andExpect(status().isNotFound());
        send(owner.token(), get("/api/v1/customer/concerns/999999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void companyConcernQueueAndUpdate() throws Exception {
        Company company = company();
        Company rival = company();
        Acct owner = customer();
        long shipmentId = shipment(company.token(), owner.phone());
        long concernId = concern(owner.token(), shipmentId);
        String path = "/api/v1/concerns/" + concernId;

        assertTrue(containsId(body(send(company.token(), get("/api/v1/concerns"))), concernId));
        assertTrue(containsId(body(send(company.token(), get("/api/v1/concerns?status=OPEN"))),
                concernId));
        assertFalse(containsId(body(send(company.token(), get("/api/v1/concerns?status=CLOSED"))),
                concernId));
        assertFalse(containsId(body(send(rival.token(), get("/api/v1/concerns"))), concernId));
        send(rival.token(), patch(path), "{\"status\":\"CLOSED\"}")
                .andExpect(status().isNotFound());

        send(company.token(), patch(path), "{}").andExpect(status().isBadRequest());
        send(company.token(), patch(path), "{\"companyResponse\":\"  \"}")
                .andExpect(status().isBadRequest());
        send(company.token(), patch(path), "{\"status\":\"NOPE\"}")
                .andExpect(status().isBadRequest());
        send(company.token(), patch(path), "{\"assignedUserId\":999999999}")
                .andExpect(status().isNotFound());

        send(company.token(), patch(path),
                "{\"status\":\"IN_PROGRESS\",\"companyResponse\":\"We are checking\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.companyResponse").value("We are checking"))
                .andExpect(jsonPath("$.respondedAt").isNotEmpty());
        send(company.token(), patch(path), "{\"status\":\"RESOLVED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // The customer sees the company's handling on their own view.
        send(owner.token(), get("/api/v1/customer/concerns/" + concernId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.companyResponse").value("We are checking"));
    }

    @Test
    void concernStatusTransitionsAreForwardOnly() throws Exception {
        Company company = company();
        Acct owner = customer();
        long shipmentId = shipment(company.token(), owner.phone());
        long concernId = concern(owner.token(), shipmentId);
        String path = "/api/v1/concerns/" + concernId;

        send(company.token(), patch(path), "{\"status\":\"IN_PROGRESS\"}")
                .andExpect(status().isOk());
        send(company.token(), patch(path), "{\"status\":\"OPEN\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(
                        "Invalid concern status transition from IN_PROGRESS to OPEN"));
        send(company.token(), patch(path), "{\"status\":\"RESOLVED\"}")
                .andExpect(status().isOk());
        send(company.token(), patch(path), "{\"status\":\"IN_PROGRESS\"}")
                .andExpect(status().isConflict());
        // Same-status is an idempotent no-op; a rejected combined update
        // applies nothing, including the company response.
        send(company.token(), patch(path), "{\"status\":\"RESOLVED\"}")
                .andExpect(status().isOk());
        send(company.token(), patch(path),
                "{\"status\":\"OPEN\",\"companyResponse\":\"should not stick\"}")
                .andExpect(status().isConflict());
        send(owner.token(), get("/api/v1/customer/concerns/" + concernId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.companyResponse").isEmpty());

        send(company.token(), patch(path), "{\"status\":\"CLOSED\"}")
                .andExpect(status().isOk());
        for (String reopen : new String[] {"OPEN", "IN_PROGRESS", "RESOLVED"}) {
            send(company.token(), patch(path),
                    "{\"status\":\"%s\"}".formatted(reopen))
                    .andExpect(status().isConflict());
        }
        send(owner.token(), get("/api/v1/customer/concerns/" + concernId))
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // Forward skips stay allowed: resolve or close straight from OPEN.
        long secondId = concern(owner.token(), shipmentId);
        send(company.token(), patch("/api/v1/concerns/" + secondId),
                "{\"status\":\"RESOLVED\"}").andExpect(status().isOk());
        long thirdId = concern(owner.token(), shipmentId);
        send(company.token(), patch("/api/v1/concerns/" + thirdId),
                "{\"status\":\"CLOSED\"}").andExpect(status().isOk());
    }

    @Test
    void concernAttachmentsUploadDownloadAndIsolation() throws Exception {
        Company company = company();
        Company rival = company();
        Acct owner = customer();
        Acct other = customer();
        long shipmentId = shipment(company.token(), owner.phone());
        long concernId = concern(owner.token(), shipmentId);
        String customerPath = "/api/v1/customer/concerns/" + concernId + "/attachments";
        String companyPath = "/api/v1/concerns/" + concernId + "/attachments";

        long customerAttachment = id(upload(owner.token(), customerPath,
                "damage.png", "image/png", PNG)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFileName").value("damage.png"))
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.uploadedByType").value("CUSTOMER")));
        long companyAttachment = id(upload(company.token(), companyPath,
                "report.pdf", "application/pdf", PDF)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadedByType").value("COMPANY")));

        // Wrong side of the fence: each upload path rejects the other role.
        upload(company.token(), customerPath, "x.png", "image/png", PNG)
                .andExpect(status().isForbidden());
        upload(owner.token(), companyPath, "x.png", "image/png", PNG)
                .andExpect(status().isForbidden());

        byte[] downloaded = send(owner.token(),
                get(customerPath + "/" + customerAttachment + "/download"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PNG, downloaded);
        // Both sides can read both attachments on the shared concern.
        send(owner.token(), get(customerPath + "/" + companyAttachment + "/download"))
                .andExpect(status().isOk());
        send(company.token(), get(companyPath + "/" + customerAttachment + "/download"))
                .andExpect(status().isOk());

        send(other.token(), get(customerPath + "/" + customerAttachment + "/download"))
                .andExpect(status().isNotFound());
        send(rival.token(), get(companyPath + "/" + customerAttachment + "/download"))
                .andExpect(status().isNotFound());
        send(owner.token(), get(customerPath + "/999999999/download"))
                .andExpect(status().isNotFound());
    }

    @Test
    void concernAttachmentValidationAndClosedConcern() throws Exception {
        Company company = company();
        Acct owner = customer();
        long shipmentId = shipment(company.token(), owner.phone());
        long concernId = concern(owner.token(), shipmentId);
        String customerPath = "/api/v1/customer/concerns/" + concernId + "/attachments";

        upload(owner.token(), customerPath, "notes.txt", "text/plain", PNG)
                .andExpect(status().isBadRequest());
        // Right name and type, wrong leading bytes.
        upload(owner.token(), customerPath, "fake.png", "image/png",
                "not a png".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest());
        upload(owner.token(), customerPath, "empty.png", "image/png", new byte[0])
                .andExpect(status().isBadRequest());
        // No file part at all.
        mockMvc.perform(multipart(customerPath)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isBadRequest());
        // Uploading to somebody else's concern is a 404, not a validation error.
        Acct other = customer();
        upload(other.token(), customerPath, "x.png", "image/png", PNG)
                .andExpect(status().isNotFound());

        send(company.token(), patch("/api/v1/concerns/" + concernId),
                "{\"status\":\"CLOSED\"}").andExpect(status().isOk());
        upload(owner.token(), customerPath, "late.png", "image/png", PNG)
                .andExpect(status().isBadRequest());
        upload(company.token(), "/api/v1/concerns/" + concernId + "/attachments",
                "late.png", "image/png", PNG)
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- returns

    @Test
    void returnRequestRulesAndCustomerViews() throws Exception {
        Company company = company();
        Acct owner = customer();
        Acct other = customer();
        Crew crew = crew(company.token());

        long undeliveredId = shipment(company.token(), owner.phone());
        send(owner.token(), post("/api/v1/customer/shipments/" + undeliveredId + "/returns"),
                "{\"reason\":\"DAMAGED\",\"description\":\"too soon\"}")
                .andExpect(status().isBadRequest());

        long deliveredId = delivered(company.token(), crew, owner.phone());
        send(other.token(), post("/api/v1/customer/shipments/" + deliveredId + "/returns"),
                "{\"reason\":\"DAMAGED\",\"description\":\"not mine\"}")
                .andExpect(status().isNotFound());
        send(owner.token(), post("/api/v1/customer/shipments/" + deliveredId + "/returns"),
                "{\"reason\":\"NOPE\",\"description\":\"bad reason\"}")
                .andExpect(status().isBadRequest());

        long returnId = id(send(owner.token(),
                post("/api/v1/customer/shipments/" + deliveredId + "/returns"),
                "{\"reason\":\"DAMAGED\",\"description\":\"Screen cracked\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shipmentId").value((int) deliveredId))
                .andExpect(jsonPath("$.reason").value("DAMAGED"))
                .andExpect(jsonPath("$.status").value("REQUESTED")));
        // One return per shipment.
        send(owner.token(), post("/api/v1/customer/shipments/" + deliveredId + "/returns"),
                "{\"reason\":\"OTHER\",\"description\":\"again\"}")
                .andExpect(status().isBadRequest());

        assertTrue(containsId(body(send(owner.token(), get("/api/v1/customer/returns"))),
                returnId));
        assertFalse(containsId(body(send(other.token(), get("/api/v1/customer/returns"))),
                returnId));
        send(owner.token(), get("/api/v1/customer/returns/" + returnId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Screen cracked"));
        send(other.token(), get("/api/v1/customer/returns/" + returnId))
                .andExpect(status().isNotFound());
        send(owner.token(), get("/api/v1/customer/returns/999999999"))
                .andExpect(status().isNotFound());

        send(owner.token(), get("/api/v1/customer/returns/" + returnId + "/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(other.token(), get("/api/v1/customer/returns/" + returnId + "/locations"))
                .andExpect(status().isNotFound());
    }

    @Test
    void companyReturnQueueUpdateAndInvalidTransitions() throws Exception {
        Fixture f = returnFixture();
        Company rival = company();
        String path = "/api/v1/returns/" + f.returnId();

        assertTrue(containsId(body(send(f.company().token(), get("/api/v1/returns"))),
                f.returnId()));
        assertTrue(containsId(body(send(f.company().token(),
                get("/api/v1/returns?status=REQUESTED"))), f.returnId()));
        assertFalse(containsId(body(send(f.company().token(),
                get("/api/v1/returns?status=APPROVED"))), f.returnId()));
        assertFalse(containsId(body(send(rival.token(), get("/api/v1/returns"))), f.returnId()));
        send(rival.token(), patch(path), "{\"status\":\"APPROVED\"}")
                .andExpect(status().isNotFound());

        // REQUESTED can only move to APPROVED or REJECTED.
        send(f.company().token(), patch(path), "{\"status\":\"RECEIVED\"}")
                .andExpect(status().isBadRequest());
        send(f.company().token(), patch(path), "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isBadRequest());
        send(f.company().token(), patch(path), "{\"companyNote\":\"no status\"}")
                .andExpect(status().isBadRequest());

        send(f.company().token(), patch(path),
                "{\"status\":\"APPROVED\",\"companyNote\":\"Pickup in two days\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.companyNote").value("Pickup in two days"));
        // Approving twice is not a valid transition either.
        send(f.company().token(), patch(path), "{\"status\":\"APPROVED\"}")
                .andExpect(status().isBadRequest());
        send(f.company().token(), patch(path), "{\"status\":\"REJECTED\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnAssignmentRules() throws Exception {
        Fixture f = returnFixture();
        String assignment = "/api/v1/returns/" + f.returnId() + "/assignment";
        String body = """
                {"driverId":%d,"vehicleId":%d,"returnDestinationAddress":"Central Depot"}"""
                .formatted(f.crew().driverId(), f.crew().vehicleId());

        // Not yet approved.
        send(f.company().token(), post(assignment), body).andExpect(status().isBadRequest());

        approve(f);
        send(f.company().token(), post(assignment), """
                {"driverId":999999999,"vehicleId":%d,"returnDestinationAddress":"Depot"}"""
                .formatted(f.crew().vehicleId()))
                .andExpect(status().isNotFound());
        send(f.company().token(), post(assignment), """
                {"driverId":%d,"vehicleId":999999999,"returnDestinationAddress":"Depot"}"""
                .formatted(f.crew().driverId()))
                .andExpect(status().isNotFound());
        send(f.company().token(), post(assignment), """
                {"driverId":%d,"vehicleId":%d,"returnDestinationAddress":"  "}"""
                .formatted(f.crew().driverId(), f.crew().vehicleId()))
                .andExpect(status().isBadRequest());

        send(f.company().token(), post(assignment), body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED_FOR_PICKUP"))
                .andExpect(jsonPath("$.assignedDriverId").value((int) f.crew().driverId()))
                .andExpect(jsonPath("$.assignedVehicleId").value((int) f.crew().vehicleId()))
                .andExpect(jsonPath("$.returnDestinationAddress").value("Central Depot"));

        // A rejected return can never be assigned.
        Fixture rejected = returnFixture();
        send(rejected.company().token(), patch("/api/v1/returns/" + rejected.returnId()),
                "{\"status\":\"REJECTED\",\"companyNote\":\"Outside window\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        send(rejected.company().token(),
                post("/api/v1/returns/" + rejected.returnId() + "/assignment"), """
                        {"driverId":%d,"vehicleId":%d,
                         "returnDestinationAddress":"Central Depot"}"""
                        .formatted(rejected.crew().driverId(), rejected.crew().vehicleId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void driverReturnListStatusLocationAndReceipt() throws Exception {
        Fixture f = returnFixture();
        approve(f);
        assign(f);
        String driverPath = "/api/v1/driver/returns/" + f.returnId();

        assertTrue(containsId(body(send(f.crew().driverToken(), get("/api/v1/driver/returns"))),
                f.returnId()));

        send(f.crew().driverToken(), post(driverPath + "/locations"),
                "{\"latitude\":91,\"longitude\":72.87}")
                .andExpect(status().isBadRequest());
        send(f.crew().driverToken(), post(driverPath + "/locations"),
                "{\"latitude\":19.07,\"longitude\":72.87,\"accuracyMeters\":12.5}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").isNotEmpty())
                .andExpect(jsonPath("$.longitude").isNotEmpty())
                .andExpect(jsonPath("$.recordedAt").isNotEmpty());

        // Driver steps must happen in order.
        send(f.crew().driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"IN_TRANSIT\"}")
                .andExpect(status().isBadRequest());
        send(f.crew().driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"RECEIVED\"}")
                .andExpect(status().isBadRequest());
        send(f.crew().driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"PICKED_UP\",\"remarks\":\"Collected\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
        send(f.crew().driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"IN_TRANSIT\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
        send(f.crew().driverToken(), post(driverPath + "/locations"),
                "{\"latitude\":19.08,\"longitude\":72.88}")
                .andExpect(status().isOk());
        send(f.crew().driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"ARRIVED_AT_DISPATCHER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARRIVED_AT_DISPATCHER"));
        // No more location pings once the return has arrived.
        send(f.crew().driverToken(), post(driverPath + "/locations"),
                "{\"latitude\":19.09,\"longitude\":72.89}")
                .andExpect(status().isBadRequest());

        // Both the customer and the company can read the location history.
        send(f.customer().token(), get("/api/v1/customer/returns/" + f.returnId() + "/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        send(f.company().token(), get("/api/v1/returns/" + f.returnId() + "/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        send(f.company().token(), patch("/api/v1/returns/" + f.returnId()),
                "{\"status\":\"RECEIVED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.receivedAt").isNotEmpty());
        assertFalse(containsId(body(send(f.crew().driverToken(), get("/api/v1/driver/returns"))),
                f.returnId()));
    }

    @Test
    void driverReturnIsolation() throws Exception {
        Fixture f = returnFixture();
        approve(f);
        assign(f);
        Crew otherCrew = crew(f.company().token());
        String driverPath = "/api/v1/driver/returns/" + f.returnId();

        assertFalse(containsId(body(send(otherCrew.driverToken(), get("/api/v1/driver/returns"))),
                f.returnId()));
        send(otherCrew.driverToken(), patch(driverPath + "/status"),
                "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isForbidden());
        send(otherCrew.driverToken(), post(driverPath + "/locations"),
                "{\"latitude\":19.07,\"longitude\":72.87}")
                .andExpect(status().isForbidden());
        send(f.crew().driverToken(), patch("/api/v1/driver/returns/999999999/status"),
                "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isNotFound());

        // Company and customer tokens cannot drive the return either.
        send(f.company().token(), patch(driverPath + "/status"), "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isForbidden());
        send(f.customer().token(), patch(driverPath + "/status"), "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isForbidden());
        send(f.customer().token(), post(driverPath + "/locations"),
                "{\"latitude\":19.07,\"longitude\":72.87}")
                .andExpect(status().isForbidden());
    }

    @Test
    void platformOperatorDriverStatusOnBehalf() throws Exception {
        Fixture f = returnFixture();
        approve(f);
        assign(f);
        String path = "/api/v1/returns/" + f.returnId() + "/driver-status";

        // A plain company admin lacks the PLATFORM_OPERATOR authority.
        send(f.company().token(), patch(path), "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isForbidden());
        send(f.customer().token(), patch(path), "{\"status\":\"PICKED_UP\"}")
                .andExpect(status().isForbidden());

        jdbcTemplate.update("update users set platform_managed = true where email = ?",
                f.company().email());
        // Operator authority also needs the platformPhone claim in the token.
        String operator = jwtService.generateToken(f.company().email(),
                "platformPhone", "+919800000000");
        send(operator, patch(path), "{\"status\":\"IN_TRANSIT\"}")
                .andExpect(status().isBadRequest());
        send(operator, patch(path),
                "{\"status\":\"PICKED_UP\",\"remarks\":\"Recorded for driver\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
    }

    @Test
    void dispatcherCanWorkConcernAndReturnQueues() throws Exception {
        Fixture f = returnFixture();
        long concernId = concern(f.customer().token(), f.shipmentId());
        int n = SEQ.incrementAndGet();
        String dispatcherEmail = "dispatcher" + n + "@example.test";
        send(f.company().token(), post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Dispatcher","email":"%s",
                 "password":"password123","role":"DISPATCHER"}""".formatted(dispatcherEmail))
                .andExpect(status().isCreated());
        String dispatcher = jwtService.generateToken(dispatcherEmail);

        assertTrue(containsId(body(send(dispatcher, get("/api/v1/concerns"))), concernId));
        assertTrue(containsId(body(send(dispatcher, get("/api/v1/returns"))), f.returnId()));
        send(dispatcher, patch("/api/v1/concerns/" + concernId),
                "{\"status\":\"IN_PROGRESS\"}")
                .andExpect(status().isOk());
        send(dispatcher, patch("/api/v1/returns/" + f.returnId()),
                "{\"status\":\"APPROVED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        // ...but a dispatcher is still not a customer or a driver.
        send(dispatcher, get("/api/v1/customer/returns")).andExpect(status().isForbidden());
        send(dispatcher, get("/api/v1/driver/returns")).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private record Company(String token, String email) {}

    private record Acct(String phone, String token) {}

    private record Crew(long driverId, long vehicleId, String driverToken) {}

    private record Fixture(Company company, Acct customer, Crew crew,
                           long shipmentId, long returnId) {}

    /** Company + verified customer + crew + delivered shipment + open return. */
    private Fixture returnFixture() throws Exception {
        Company company = company();
        Acct customer = customer();
        Crew crew = crew(company.token());
        long shipmentId = delivered(company.token(), crew, customer.phone());
        long returnId = id(send(customer.token(),
                post("/api/v1/customer/shipments/" + shipmentId + "/returns"),
                "{\"reason\":\"DEFECTIVE\",\"description\":\"Stopped working\"}")
                .andExpect(status().isCreated()));
        return new Fixture(company, customer, crew, shipmentId, returnId);
    }

    private void approve(Fixture f) throws Exception {
        send(f.company().token(), patch("/api/v1/returns/" + f.returnId()),
                "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
    }

    private void assign(Fixture f) throws Exception {
        send(f.company().token(), post("/api/v1/returns/" + f.returnId() + "/assignment"), """
                {"driverId":%d,"vehicleId":%d,"returnDestinationAddress":"Central Depot"}"""
                .formatted(f.crew().driverId(), f.crew().vehicleId()))
                .andExpect(status().isOk());
    }

    private Company company() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "admin@c" + n + ".test";
        String token = body(send(null, post("/api/v1/auth/register"), """
                {"companyName":"Company %1$d","companyEmail":"office@c%1$d.test",
                 "companyPhone":"%2$s","address":"Main Road","firstName":"Ada",
                 "lastName":"Admin","email":"%3$s","password":"password123"}"""
                .formatted(n, nextPhone(), email))
                .andExpect(status().isCreated())).get("accessToken").asText();
        return new Company(token, email);
    }

    private Acct customer() throws Exception {
        return customer(nextPhone());
    }

    private Acct customer(String phone) throws Exception {
        registerOnly(phone);
        String token = body(send(null, post("/api/v1/customer/auth/verify-phone"),
                phoneCodeJson(phone, code(phone, "CUSTOMER_PHONE_VERIFICATION")))
                .andExpect(status().isOk())).get("accessToken").asText();
        return new Acct(phone, token);
    }

    private void registerOnly(String phone) throws Exception {
        String email = "cust" + SEQ.incrementAndGet() + "@example.test";
        send(null, post("/api/v1/customer/auth/register"), registerJson(phone, email))
                .andExpect(status().isCreated());
    }

    private Crew crew(String admin) throws Exception {
        int n = SEQ.incrementAndGet();
        String nextYear = LocalDate.now().plusYears(1).toString();
        long driverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"D%1$d","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"%2$s","licenseNumber":"L%1$d",
                 "licenseExpiryDate":"%3$s"}""".formatted(n, nextPhone(), nextYear)));
        long vehicleId = id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"V%1$d","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"R%1$d","insuranceExpiryDate":"%2$s"}"""
                .formatted(n, nextYear)));
        String driverEmail = "driver" + n + "@example.test";
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"%s",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(driverEmail, driverId))
                .andExpect(status().isCreated());
        return new Crew(driverId, vehicleId, jwtService.generateToken(driverEmail));
    }

    private long shipment(String admin, String customerPhone) throws Exception {
        return id(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane","customerPhone":"%s",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""".formatted(customerPhone))
                .andExpect(status().isCreated()));
    }

    private void outForDelivery(String admin, Crew crew, long shipmentId) throws Exception {
        send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(crew.driverId(), crew.vehicleId()))
                .andExpect(status().isOk());
        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT",
                "OUT_FOR_DELIVERY"}) {
            send(admin, patch("/api/v1/shipments/" + shipmentId + "/status"),
                    "{\"status\":\"%s\"}".formatted(next)).andExpect(status().isOk());
        }
    }

    /** Delivered via proof upload + admin delivery exception, as in the delivery tests. */
    private long delivered(String admin, Crew crew, String customerPhone) throws Exception {
        long shipmentId = shipment(admin, customerPhone);
        outForDelivery(admin, crew, shipmentId);
        mockMvc.perform(multipart("/api/v1/shipments/" + shipmentId + "/documents")
                        .file(new MockMultipartFile("file", "proof.png", "image/png", PNG))
                        .param("documentType", "DELIVERY_PROOF")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isCreated());
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver has no account\"}").andExpect(status().isOk());
        return shipmentId;
    }

    private long concern(String customerToken, long shipmentId) throws Exception {
        return id(send(customerToken,
                post("/api/v1/customer/shipments/" + shipmentId + "/concerns"),
                "{\"category\":\"DELIVERY_DELAY\",\"description\":\"Still waiting\"}")
                .andExpect(status().isCreated()));
    }

    private String code(String phone, String purpose) {
        return otpChallengeService.localInbox(phone).stream()
                .filter(entry -> entry.purpose().equals(purpose) && entry.valid())
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "No valid " + purpose + " code in local inbox for " + phone))
                .code();
    }

    private String wrongCode(String actual) {
        return "000000".equals(actual) ? "111111" : "000000";
    }

    private String nextPhone() {
        return "+9198" + String.format("%08d", SEQ.incrementAndGet());
    }

    private String registerJson(String phone, String email) {
        return """
                {"phoneNumber":"%s","email":"%s","password":"password123"}"""
                .formatted(phone, email);
    }

    private String phoneJson(String phone) {
        return "{\"phoneNumber\":\"%s\"}".formatted(phone);
    }

    private String phoneCodeJson(String phone, String code) {
        return "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(phone, code);
    }

    private String loginJson(String phone, String password) {
        return "{\"phoneNumber\":\"%s\",\"password\":\"%s\"}".formatted(phone, password);
    }

    private String resetJson(String phone, String token, String newPassword) {
        return """
                {"phoneNumber":"%s","token":"%s","newPassword":"%s"}"""
                .formatted(phone, token, newPassword);
    }

    private ResultActions upload(String token, String path, String fileName,
                                 String contentType, byte[] content) throws Exception {
        return mockMvc.perform(multipart(path)
                .file(new MockMultipartFile("file", fileName, contentType, content))
                .header("Authorization", "Bearer " + token));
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

    private boolean containsId(JsonNode array, long id) {
        for (JsonNode entry : array) {
            if (entry.has("id") && entry.get("id").asLong() == id) {
                return true;
            }
        }
        return false;
    }
}
