package com.manzilflow;

import com.manzilflow.support.LocalApiTests;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.notification.repository.EmailOutboxRepository;
import com.manzilflow.platform.repository.PlatformAuditLogRepository;
import com.manzilflow.ondemand.entity.GoDriverApplication;
import com.manzilflow.ondemand.entity.GoFareRule;
import com.manzilflow.ondemand.repository.GoDriverApplicationRepository;
import com.manzilflow.ondemand.repository.GoFareRuleRepository;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.security.service.LoginSecurityService;
import org.junit.jupiter.api.BeforeEach;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for ManzilFlow Go orders, customer profile/places and the
 * platform "people" views (GoController, GoProfileController, GoPeopleController).
 *
 * Actors are seeded through the public API: customers register and verify their
 * phone with the local OTP inbox, drivers are created under a company and sign
 * in with a phone code, and the super admin uses the platform principal from
 * the test properties. Two fixtures have no creation API and are seeded via
 * repositories: fare rules (normally inserted by Flyway migration V31, which
 * is disabled here) and the Go driver-application row that links an approved
 * driver to the platform activity/settlement endpoints.
 */
// The local profile keeps a readable copy of each code, which stands in for the SMS.
class GoOrderProfilePeopleEndpointTests extends LocalApiTests {

    private static final long MISSING_ID = 999_999_999L;
    private static final AtomicInteger SEQ = new AtomicInteger();

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private GoFareRuleRepository fareRules;

    @Autowired
    private GoDriverApplicationRepository driverApplications;

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private PlatformAuditLogRepository auditLogs;

    @Autowired
    private EmailOutboxRepository emailOutbox;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    /** Canonical V31 fare rules, restored before each test (one test edits them). */
    @BeforeEach
    void seedFareRules() {
        fareRule("BIKE", "20", "8", "40");
        fareRule("AUTO", "40", "12", "80");
        fareRule("MINI_TRUCK", "150", "25", "300");
    }

    private void fareRule(String vehicleType, String base, String perKm, String min) {
        GoFareRule rule = new GoFareRule();
        rule.setVehicleType(vehicleType);
        rule.setBaseFare(new BigDecimal(base));
        rule.setPerKm(new BigDecimal(perKm));
        rule.setMinFare(new BigDecimal(min));
        rule.setCommissionPct(new BigDecimal("10"));
        fareRules.save(rule);
    }

    // ------------------------------------------------------------------ auth

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        send(null, post("/api/v1/go/quote"), quoteBody()).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/go/orders"), orderBody("BIKE")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/orders")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/orders/1")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/me")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/driver/jobs")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/driver/earnings")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/go/orders/1/messages")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/go/driver/jobs/1/messages"), "{\"message\":\"hello\"}").andExpect(status().isUnauthorized());
        send(null, get("/api/v1/platform/go/orders")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/platform/go/drivers")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/platform/go/fares")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/platform/go/customers")).andExpect(status().isUnauthorized());
        send("not-a-real-token", get("/api/v1/go/orders")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongRolesAreForbidden() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        String owner = owner();

        // A customer cannot use driver or platform routes.
        send(customer.token(), get("/api/v1/go/driver/jobs")).andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/go/driver/earnings")).andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/go/driver/jobs/1/messages")).andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/platform/go/orders")).andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/platform/go/fares")).andExpect(status().isForbidden());
        send(customer.token(), get("/api/v1/platform/go/customers")).andExpect(status().isForbidden());

        // A driver cannot use customer or platform routes.
        send(driver.token(), post("/api/v1/go/quote"), quoteBody()).andExpect(status().isForbidden());
        send(driver.token(), get("/api/v1/go/orders")).andExpect(status().isForbidden());
        send(driver.token(), get("/api/v1/go/orders/1/messages")).andExpect(status().isForbidden());
        send(driver.token(), get("/api/v1/go/me")).andExpect(status().isForbidden());
        send(driver.token(), get("/api/v1/platform/go/orders")).andExpect(status().isForbidden());

        // The super admin and a company admin are not Go customers or drivers.
        send(owner, post("/api/v1/go/quote"), quoteBody()).andExpect(status().isForbidden());
        send(owner, get("/api/v1/go/me")).andExpect(status().isForbidden());
        send(owner, get("/api/v1/go/driver/jobs")).andExpect(status().isForbidden());
        send(driver.adminToken(), get("/api/v1/go/orders")).andExpect(status().isForbidden());
        send(driver.adminToken(), get("/api/v1/platform/go/customers"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------- quote and order

    @Test
    void quoteReturnsEveryVehicleTypeAndValidatesCoordinates() throws Exception {
        CustomerAccount customer = customer();

        // Same pickup and drop: zero distance, so every line is the minimum fare.
        JsonNode samePoint = body(send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5204,"dropLng":73.8567}""")
                .andExpect(status().isOk()));
        assertEquals(3, samePoint.size());
        assertEquals("BIKE", samePoint.get(0).get("vehicleType").asText());
        assertDecimal("0", samePoint.get(0).get("distanceKm"));
        assertDecimal("40.00", samePoint.get(0).get("fare"));
        assertEquals("AUTO", samePoint.get(1).get("vehicleType").asText());
        assertDecimal("80.00", samePoint.get(1).get("fare"));
        assertEquals("MINI_TRUCK", samePoint.get(2).get("vehicleType").asText());
        assertDecimal("300.00", samePoint.get(2).get("fare"));

        JsonNode trip = body(send(customer.token(), post("/api/v1/go/quote"), quoteBody())
                .andExpect(status().isOk()));
        assertTrue(trip.get(0).get("distanceKm").decimalValue().signum() > 0);
        assertTrue(trip.get(0).get("fare").decimalValue()
                .compareTo(new BigDecimal("40")) >= 0);

        // Out-of-range and missing coordinates are rejected.
        send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":91,"pickupLng":73.8567,"dropLat":18.5314,"dropLng":73.8446}""")
                .andExpect(status().isBadRequest());
        send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":-181,"dropLat":18.5314,"dropLng":73.8446}""")
                .andExpect(status().isBadRequest());
        send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5314}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void createOrderValidationUnknownVehicleAndReadBack() throws Exception {
        CustomerAccount customer = customer();

        send(customer.token(), post("/api/v1/go/orders"), orderBody("PLANE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unknown vehicle type"));
        send(customer.token(), post("/api/v1/go/orders"), """
                {"vehicleType":"BIKE","pickupAddress":" ","pickupLat":18.5204,"pickupLng":73.8567,
                 "dropAddress":"Drop Street","dropLat":18.5314,"dropLng":73.8446,
                 "receiverName":"Ria Receiver","receiverPhone":"+919812345678"}""")
                .andExpect(status().isBadRequest());
        send(customer.token(), post("/api/v1/go/orders"), """
                {"vehicleType":"BIKE","pickupAddress":"Pickup Street","pickupLat":100,"pickupLng":73.8567,
                 "dropAddress":"Drop Street","dropLat":18.5314,"dropLng":73.8446,
                 "receiverName":"Ria Receiver","receiverPhone":"+919812345678"}""")
                .andExpect(status().isBadRequest());
        send(customer.token(), post("/api/v1/go/orders"), """
                {"vehicleType":"BIKE","pickupAddress":"Pickup Street","pickupLat":18.5204,"pickupLng":73.8567,
                 "dropAddress":"Drop Street","dropLat":18.5314,"dropLng":73.8446,
                 "receiverName":"","receiverPhone":"+919812345678"}""")
                .andExpect(status().isBadRequest());

        // Vehicle type is case-insensitive; the customer sees the delivery code.
        JsonNode created = body(send(customer.token(), post("/api/v1/go/orders"), orderBody("bike"))
                .andExpect(status().isCreated()));
        long orderId = created.get("id").asLong();
        assertEquals("REQUESTED", created.get("status").asText());
        assertEquals("BIKE", created.get("vehicleType").asText());
        assertEquals("CASH", created.get("paymentMode").asText());
        assertEquals(customer.phone(), created.get("customerPhone").asText());
        assertTrue(created.get("deliveryCode").asText().matches("\\d{6}"));
        assertDecimal("40.00", created.get("fare"));

        JsonNode list = body(send(customer.token(), get("/api/v1/go/orders"))
                .andExpect(status().isOk()));
        assertTrue(containsId(list, orderId));
        send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        send(customer.token(), get("/api/v1/go/orders/" + MISSING_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    void multiStopQuoteAndOrderPreserveOrderedStops() throws Exception {
        CustomerAccount customer = customer();
        String route = """
                {"pickupLat":18.5204,"pickupLng":73.8567,
                 "stops":[
                   {"address":"Stop One","latitude":18.5250,"longitude":73.8500},
                   {"address":"Stop Two","latitude":18.5300,"longitude":73.8450}],
                 "dropLat":18.5350,"dropLng":73.8400}
                """;
        JsonNode quote = body(send(customer.token(), post("/api/v1/go/quote"), route)
                .andExpect(status().isOk()));
        assertTrue(quote.get(0).get("distanceKm").decimalValue().signum() > 0);

        String order = """
                {"vehicleType":"BIKE","pickupAddress":"Pickup","pickupLat":18.5204,"pickupLng":73.8567,
                 "stops":[
                   {"address":"Stop One","latitude":18.5250,"longitude":73.8500},
                   {"address":"Stop Two","latitude":18.5300,"longitude":73.8450}],
                 "dropAddress":"Drop","dropLat":18.5350,"dropLng":73.8400,
                 "receiverName":"Ria Receiver","receiverPhone":"+919812345678"}
                """;
        JsonNode created = body(send(customer.token(), post("/api/v1/go/orders"), order)
                .andExpect(status().isCreated()));
        assertEquals(2, created.get("stops").size());
        assertEquals("Stop One", created.get("stops").get(0).get("address").asText());
        assertEquals("Stop Two", created.get("stops").get(1).get("address").asText());
        JsonNode readBack = body(send(customer.token(), get("/api/v1/go/orders/" + created.get("id").asLong()))
                .andExpect(status().isOk()));
        assertEquals("Stop One", readBack.get("stops").get(0).get("address").asText());
        assertEquals("Stop Two", readBack.get("stops").get(1).get("address").asText());

        send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5350,"dropLng":73.8400,
                 "stops":[{"address":"Bad stop","latitude":91,"longitude":73.85}]}
                """).andExpect(status().isBadRequest());
        send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5350,"dropLng":73.8400,
                 "stops":[
                   {"address":"1","latitude":18.52,"longitude":73.85},
                   {"address":"2","latitude":18.52,"longitude":73.85},
                   {"address":"3","latitude":18.52,"longitude":73.85},
                   {"address":"4","latitude":18.52,"longitude":73.85},
                   {"address":"5","latitude":18.52,"longitude":73.85},
                   {"address":"6","latitude":18.52,"longitude":73.85}]}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void ordersAreInvisibleToOtherCustomers() throws Exception {
        CustomerAccount ownerCustomer = customer();
        CustomerAccount stranger = customer();
        long orderId = createOrder(ownerCustomer).get("id").asLong();

        send(stranger.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isNotFound());
        send(stranger.token(), post("/api/v1/go/orders/" + orderId + "/cancel"),
                "{\"reason\":\"not mine\"}").andExpect(status().isNotFound());
        send(stranger.token(), post("/api/v1/go/orders/" + orderId + "/rating"),
                "{\"rating\":5}").andExpect(status().isNotFound());
        JsonNode strangerList = body(send(stranger.token(), get("/api/v1/go/orders"))
                .andExpect(status().isOk()));
        assertFalse(containsId(strangerList, orderId));
    }

    @Test
    void customerCancelLifecycleAndStateViolations() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();

        long requested = createOrder(customer).get("id").asLong();
        send(customer.token(), post("/api/v1/go/orders/" + requested + "/cancel"),
                "{\"reason\":\"Changed my mind\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Changed my mind"));
        // A cancelled order cannot be cancelled again.
        send(customer.token(), post("/api/v1/go/orders/" + requested + "/cancel"), "{}")
                .andExpect(status().isBadRequest());

        // No body at all is allowed and gets the default reason.
        long noBody = createOrder(customer).get("id").asLong();
        send(customer.token(), post("/api/v1/go/orders/" + noBody + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelReason").value("Cancelled by customer"));

        // Assigned orders can still be cancelled by the customer...
        long assigned = createOrder(customer).get("id").asLong();
        assign(assigned, driver.driverId());
        send(customer.token(), post("/api/v1/go/orders/" + assigned + "/cancel"), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // ...but once picked up they cannot.
        long pickedUp = createOrder(customer).get("id").asLong();
        assign(pickedUp, driver.driverId());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + pickedUp + "/pickup"))
                .andExpect(status().isOk());
        send(customer.token(), post("/api/v1/go/orders/" + pickedUp + "/cancel"), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("This order can no longer be cancelled"));
        send(customer.token(), post("/api/v1/go/orders/" + MISSING_ID + "/cancel"), "{}")
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ platform

    @Test
    void platformListsAssignsReassignsAndCancels() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount first = driver();
        DriverAccount second = driver();
        long orderId = createOrder(customer).get("id").asLong();

        JsonNode allOrders = body(send(owner(), get("/api/v1/platform/go/orders"))
                .andExpect(status().isOk()));
        JsonNode listed = findById(allOrders, orderId);
        assertTrue(listed != null, "platform order list should contain the new order");
        // The delivery code is only ever shown to the owning customer.
        assertTrue(listed.get("deliveryCode") == null || listed.get("deliveryCode").isNull());

        JsonNode drivers = body(send(owner(), get("/api/v1/platform/go/drivers"))
                .andExpect(status().isOk()));
        assertTrue(containsId(drivers, first.driverId()));
        assertTrue(containsId(drivers, second.driverId()));

        send(owner(), post("/api/v1/platform/go/orders/" + MISSING_ID + "/assign"),
                "{\"driverId\":" + first.driverId() + "}").andExpect(status().isNotFound());
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + MISSING_ID + "}").andExpect(status().isNotFound());
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"), "{}")
                .andExpect(status().isBadRequest());

        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + first.driverId() + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.driverPhone").value(first.phone()));

        // Reassignment to another driver is allowed before delivery.
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + second.driverId() + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverPhone").value(second.phone()));
        JsonNode firstJobs = body(send(first.token(), get("/api/v1/go/driver/jobs"))
                .andExpect(status().isOk()));
        assertFalse(containsId(firstJobs, orderId));

        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/cancel"),
                "{\"reason\":\"No driver available\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("No driver available"));
        // Finished orders can neither be cancelled nor assigned again.
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/cancel"), "{}")
                .andExpect(status().isBadRequest());
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + first.driverId() + "}").andExpect(status().isBadRequest());
        send(owner(), post("/api/v1/platform/go/orders/" + MISSING_ID + "/cancel"), "{}")
                .andExpect(status().isNotFound());
    }

@Test
    void reassignFromPickedUpRotatesCodeAndNotifiesEveryone() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount first = driver();
        DriverAccount second = driver();
        // The new driver has a known Go location; the order map should be
        // seeded from it on reassignment.
        updateDriver(second.driverId(), d -> {
            d.setGoVehicleType("BIKE");
            d.setGoLat(new BigDecimal("18.530000"));
            d.setGoLng(new BigDecimal("73.850000"));
            d.setGoLocationAt(java.time.Instant.now());
        });
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        String oldCode = created.get("deliveryCode").asText();

        // Offline drivers can still be assigned by the super admin.
        JsonNode assigned = body(send(owner(),
                post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + first.driverId() + "}").andExpect(status().isOk()));
        assertEquals(first.driverId(), assigned.get("driverId").asLong());
        send(first.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        // Burn four of the five code attempts before the reassignment.
        for (int i = 0; i < 4; i++) {
            send(first.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                    "{\"code\":\"" + wrongCode(oldCode) + "\"}")
                    .andExpect(status().isBadRequest());
        }

        JsonNode reassigned = body(send(owner(),
                post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + second.driverId() + "}").andExpect(status().isOk()));
        assertEquals("ASSIGNED", reassigned.get("status").asText());
        assertEquals(second.driverId(), reassigned.get("driverId").asLong());
        assertTrue(reassigned.get("pickedUpAt").isNull());
        assertDecimal("18.53", reassigned.get("driverLat"));
        assertDecimal("73.85", reassigned.get("driverLng"));

        // The delivery code rotated and the attempt counter reset.
        String newCode = body(send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk())).get("deliveryCode").asText();
        assertNotEquals(oldCode, newCode);

        // The old driver lost the job and was told; the new driver and the
        // customer were told too, in-app and by email.
        JsonNode firstJobs = body(send(first.token(), get("/api/v1/go/driver/jobs"))
                .andExpect(status().isOk()));
        assertFalse(containsId(firstJobs, orderId));
        assertTrue(hasNotification(first.token(), "Go job reassigned", orderId));
        assertTrue(notificationMessage(second.token(), "New Go job", orderId)
                .contains("already picked up"));
        assertTrue(hasNotification(customer.token(), "Driver assigned to your delivery", orderId));
        assertTrue(hasNotification(customer.token(), "Your driver has changed", orderId));
        assertTrue(emailOutbox.findAll().stream().anyMatch(mail ->
                mail.getSubject().equals("Go job #" + orderId + " reassigned")));
        assertTrue(emailOutbox.findAll().stream().anyMatch(mail ->
                mail.getToAddress().equals(customer.email())
                        && mail.getSubject().equals("Your driver has changed")));
        assertTrue(auditLogs.findAll().stream().anyMatch(log ->
                log.getAction().equals("GO_ORDER_REASSIGNED")
                        && log.getDetail().contains("Go order " + orderId)
                        && log.getDetail().contains("previous driver " + first.driverId())
                        && log.getDetail().contains("previous status PICKED_UP")));

        // The old code no longer delivers; the new one does (which also
        // proves the attempt counter was reset by the reassignment).
        send(second.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        send(second.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + oldCode + "\"}").andExpect(status().isBadRequest());
        send(second.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + newCode + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void assignRejectsSameDriverBusyWrongVehicleAndExpiredLicence() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount first = driver();
        DriverAccount second = driver();
        DriverAccount third = driver();
        long orderId = createOrder(customer).get("id").asLong();
        long otherOrderId = createOrder(customer).get("id").asLong();
        assign(orderId, first.driverId());

        // Same driver again: conflict, not a silent reset.
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + first.driverId() + "}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("This order is already assigned to this driver"));
        // Busy driver on another order: conflict.
        send(owner(), post("/api/v1/platform/go/orders/" + otherOrderId + "/assign"),
                "{\"driverId\":" + first.driverId() + "}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("Driver already has an active Go delivery"));
        // Wrong vehicle type: rejected.
        updateDriver(second.driverId(), d -> d.setGoVehicleType("AUTO"));
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + second.driverId() + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("This order needs a different vehicle"));
        // Expired licence: rejected.
        updateDriver(second.driverId(), d -> {
            d.setGoVehicleType("BIKE");
            d.setLicenseExpiryDate(LocalDate.now().minusDays(1));
        });
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + second.driverId() + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Cannot assign a driver with an expired license"));
        updateDriver(second.driverId(),
                d -> d.setLicenseExpiryDate(LocalDate.now().plusYears(1)));
        assign(orderId, second.driverId());

        // Reassigning the other order onto the now-busy second driver fails.
        assign(otherOrderId, third.driverId());
        send(owner(), post("/api/v1/platform/go/orders/" + otherOrderId + "/assign"),
                "{\"driverId\":" + second.driverId() + "}")
                .andExpect(status().isConflict());

        // The driver list exposes online/busy/vehicle for the assign dialog.
        JsonNode drivers = body(send(owner(), get("/api/v1/platform/go/drivers"))
                .andExpect(status().isOk()));
        JsonNode secondOption = findById(drivers, second.driverId());
        assertEquals(false, secondOption.get("online").asBoolean());
        assertEquals(true, secondOption.get("busy").asBoolean());
        assertEquals("BIKE", secondOption.get("vehicleType").asText());
        JsonNode firstOption = findById(drivers, first.driverId());
        assertEquals(false, firstOption.get("busy").asBoolean());
    }

    @Test
    void boardAcceptRequiresOnlineAndNewOrderNotifiesEligibleDrivers() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount online = driver();
        DriverAccount offline = driver();
        DriverAccount wrongVehicle = driver();
        DriverAccount busy = driver();
        DriverAccount farAway = driver();
        updateDriver(offline.driverId(), d -> d.setGoVehicleType("BIKE"));
        updateDriver(wrongVehicle.driverId(), d -> {
            d.setGoVehicleType("AUTO");
            d.setGoOnline(true);
        });
        updateDriver(busy.driverId(), d -> {
            d.setGoVehicleType("BIKE");
            d.setGoOnline(true);
        });
        updateDriver(farAway.driverId(), d -> {
            d.setGoVehicleType("BIKE");
            d.setGoOnline(true);
            d.setGoLat(new BigDecimal("19.076000"));
            d.setGoLng(new BigDecimal("72.877700"));
            d.setGoLocationAt(java.time.Instant.now());
        });
        // The busy driver already holds a job when the new request arrives.
        long busyOrderId = createOrder(customer).get("id").asLong();
        assign(busyOrderId, busy.driverId());
        // Going online through the board endpoint, near the pickup point.
        send(online.token(), post("/api/v1/go/driver/online"),
                "{\"online\":true,\"latitude\":18.5204,\"longitude\":73.8567}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.online").value(true));
        updateDriver(online.driverId(), d -> d.setGoVehicleType("BIKE"));

        long orderId = createOrder(customer).get("id").asLong();
        // Only the online, idle, vehicle-matched, nearby driver is alerted.
        assertTrue(hasNotification(online.token(), "New Go delivery request", orderId));
        assertFalse(hasNotification(offline.token(), "New Go delivery request", orderId));
        assertFalse(hasNotification(wrongVehicle.token(), "New Go delivery request", orderId));
        assertFalse(hasNotification(busy.token(), "New Go delivery request", orderId));
        assertFalse(hasNotification(farAway.token(), "New Go delivery request", orderId));

        JsonNode available = body(send(online.token(), get("/api/v1/go/driver/available"))
                .andExpect(status().isOk()));
        assertTrue(containsId(available, orderId));
        JsonNode offlineBoard = body(send(offline.token(), get("/api/v1/go/driver/available"))
                .andExpect(status().isOk()));
        assertEquals(0, offlineBoard.size());

        // Accepting from the board requires being online.
        send(offline.token(), post("/api/v1/go/driver/jobs/" + orderId + "/accept"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("Go online before accepting a delivery"));
        send(wrongVehicle.token(), post("/api/v1/go/driver/jobs/" + orderId + "/accept"))
                .andExpect(status().isBadRequest());
        JsonNode accepted = body(send(online.token(),
                post("/api/v1/go/driver/jobs/" + orderId + "/accept"))
                .andExpect(status().isOk()));
        assertEquals("ASSIGNED", accepted.get("status").asText());
        assertEquals(online.driverId(), accepted.get("driverId").asLong());
        assertTrue(hasNotification(customer.token(),
                "Driver assigned to your delivery", orderId));
    }

    @Test
    void customerInAppNotificationsOnAssignPickupDeliverAndCancel() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        assign(orderId, driver.driverId());
        assertTrue(hasNotification(customer.token(),
                "Driver assigned to your delivery", orderId));
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        assertTrue(hasNotification(customer.token(), "Your parcel was picked up", orderId));
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + created.get("deliveryCode").asText() + "\"}")
                .andExpect(status().isOk());
        assertTrue(hasNotification(customer.token(), "Delivered", orderId));

        long customerCancelled = createOrder(customer).get("id").asLong();
        send(customer.token(), post("/api/v1/go/orders/" + customerCancelled + "/cancel"),
                "{}").andExpect(status().isOk());
        assertTrue(hasNotification(customer.token(),
                "Your order was cancelled", customerCancelled));

        long supportCancelled = createOrder(customer).get("id").asLong();
        assign(supportCancelled, driver.driverId());
        send(owner(), post("/api/v1/platform/go/orders/" + supportCancelled + "/cancel"),
                "{\"reason\":\"No driver available\"}").andExpect(status().isOk());
        assertTrue(hasNotification(customer.token(),
                "Your order was cancelled", supportCancelled));
    }

    @Test
    void deliveredOrdersCannotBeAssignedOrCancelledByPlatform() throws Exception {
        DeliveredOrder delivered = deliveredOrder();
        DriverAccount other = driver();

        send(owner(), post("/api/v1/platform/go/orders/" + delivered.orderId() + "/assign"),
                "{\"driverId\":" + other.driverId() + "}").andExpect(status().isBadRequest());
        send(owner(), post("/api/v1/platform/go/orders/" + delivered.orderId() + "/cancel"), "{}")
                .andExpect(status().isBadRequest());
        send(delivered.customer().token(),
                post("/api/v1/go/orders/" + delivered.orderId() + "/cancel"), "{}")
                .andExpect(status().isBadRequest());
        // The driver can no longer pick up or report location for it either.
        send(delivered.driver().token(),
                post("/api/v1/go/driver/jobs/" + delivered.orderId() + "/pickup"))
                .andExpect(status().isBadRequest());
        send(delivered.driver().token(),
                post("/api/v1/go/driver/jobs/" + delivered.orderId() + "/location"),
                "{\"latitude\":18.52,\"longitude\":73.85}").andExpect(status().isBadRequest());
    }

    @Test
    void fareRulesListUpdateAndValidation() throws Exception {
        CustomerAccount customer = customer();

        JsonNode fares = body(send(owner(), get("/api/v1/platform/go/fares"))
                .andExpect(status().isOk()));
        assertEquals(3, fares.size());
        assertEquals("BIKE", fares.get(0).get("vehicleType").asText());
        assertDecimal("20", fares.get(0).get("baseFare"));
        assertDecimal("10", fares.get(0).get("commissionPct"));

        // Invalid values are rejected before anything changes.
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":-1,\"perKm\":8,\"minFare\":40}").andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8}").andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":40,\"commissionPct\":51}")
                .andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":40,\"commissionPct\":-1}")
                .andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/HELICOPTER"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":40}").andExpect(status().isNotFound());

        // A valid update (path is case-insensitive) feeds straight into quotes.
        JsonNode fare = body(send(owner(), put("/api/v1/platform/go/fares/bike"),
                "{\"baseFare\":30,\"perKm\":10,\"minFare\":55,\"commissionPct\":12}")
                .andExpect(status().isOk()));
        assertEquals("BIKE", fare.get("vehicleType").asText());
        assertDecimal("55", fare.get("minFare"));
        JsonNode quote = body(send(customer.token(), post("/api/v1/go/quote"), """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5204,"dropLng":73.8567}""")
                .andExpect(status().isOk()));
        assertDecimal("55.00", quote.get(0).get("fare"));

        // Omitting commissionPct keeps the previously stored value.
        JsonNode updated = body(send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":40}").andExpect(status().isOk()));
        assertDecimal("12", updated.get("commissionPct"));
    }

    @Test
    void fareUpdateRejectsAllZeroButAllowsSingleZeroFields() throws Exception {
        // All three fare fields zero would make every ride free.
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":0,\"perKm\":0,\"minFare\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "At least one fare value must be greater than zero"));
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":0.00,\"perKm\":0,\"minFare\":0,\"commissionPct\":12}")
                .andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":-1,\"minFare\":40}")
                .andExpect(status().isBadRequest());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":-1}")
                .andExpect(status().isBadRequest());
        // Nothing mutated.
        JsonNode fares = body(send(owner(), get("/api/v1/platform/go/fares"))
                .andExpect(status().isOk()));
        assertDecimal("20", fares.get(0).get("baseFare"));
        assertDecimal("40", fares.get(0).get("minFare"));

        // Individual zeros are legitimate pricing shapes.
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":0,\"perKm\":8,\"minFare\":40}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseFare").value(0));
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":0,\"minFare\":0}")
                .andExpect(status().isOk());
        send(owner(), put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":0,\"perKm\":0,\"minFare\":40}")
                .andExpect(status().isOk());
        // Zero commission stays legal.
        JsonNode zeroCommission = body(send(owner(),
                put("/api/v1/platform/go/fares/BIKE"),
                "{\"baseFare\":20,\"perKm\":8,\"minFare\":40,\"commissionPct\":0}")
                .andExpect(status().isOk()));
        assertDecimal("0", zeroCommission.get("commissionPct"));
    }

    // -------------------------------------------------------------- driver

    @Test
    void driverJobsPickupLocationAndDeliverHappyPath() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        String code = created.get("deliveryCode").asText();

        // Before assignment the job is not the driver's to touch.
        JsonNode jobs = body(send(driver.token(), get("/api/v1/go/driver/jobs"))
                .andExpect(status().isOk()));
        assertFalse(containsId(jobs, orderId));
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isNotFound());

        assign(orderId, driver.driverId());
        jobs = body(send(driver.token(), get("/api/v1/go/driver/jobs")).andExpect(status().isOk()));
        JsonNode job = findById(jobs, orderId);
        assertTrue(job != null, "assigned job should be listed for the driver");
        assertTrue(job.get("deliveryCode") == null || job.get("deliveryCode").isNull());

        // Location can be reported while assigned; bad coordinates cannot.
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/location"),
                "{\"latitude\":18.521,\"longitude\":73.857}").andExpect(status().isNoContent());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/location"),
                "{\"latitude\":91,\"longitude\":73.857}").andExpect(status().isBadRequest());
        JsonNode tracked = body(send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk()));
        assertTrue(tracked.hasNonNull("driverLat"), "driver location should be visible");
        assertTrue(tracked.hasNonNull("driverLocationAt"));

        // Delivery before pickup is a state violation.
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + code + "\"}").andExpect(status().isBadRequest());

        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"))
                .andExpect(jsonPath("$.pickedUpAt").isNotEmpty());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isBadRequest());

        String wrong = wrongCode(code);
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + wrong + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Incorrect delivery code"));
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + code + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveredAt").isNotEmpty());

        jobs = body(send(driver.token(), get("/api/v1/go/driver/jobs")).andExpect(status().isOk()));
        assertFalse(containsId(jobs, orderId));
        send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void wrongDriverCannotPickupLocateDeliverOrRateCustomer() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount assigned = driver();
        DriverAccount stranger = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        String code = created.get("deliveryCode").asText();
        assign(orderId, assigned.driverId());

        JsonNode strangerJobs = body(send(stranger.token(), get("/api/v1/go/driver/jobs"))
                .andExpect(status().isOk()));
        assertFalse(containsId(strangerJobs, orderId));
        send(stranger.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isNotFound());
        send(stranger.token(), post("/api/v1/go/driver/jobs/" + orderId + "/location"),
                "{\"latitude\":18.52,\"longitude\":73.85}").andExpect(status().isNotFound());
        send(stranger.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + code + "\"}").andExpect(status().isNotFound());
        send(stranger.token(), post("/api/v1/go/driver/jobs/" + orderId + "/rate-customer"),
                "{\"rating\":5}").andExpect(status().isNotFound());
        send(assigned.token(), post("/api/v1/go/driver/jobs/" + MISSING_ID + "/pickup"))
                .andExpect(status().isNotFound());
    }

    @Test
    void customerAndAssignedDriverCanChatButOtherAccountsCannot() throws Exception {
        CustomerAccount customer = customer();
        CustomerAccount stranger = customer();
        DriverAccount assigned = driver();
        DriverAccount otherDriver = driver();
        long orderId = createOrder(customer).get("id").asLong();
        String customerMessages = "/api/v1/go/orders/" + orderId + "/messages";
        String driverMessages = "/api/v1/go/driver/jobs/" + orderId + "/messages";

        send(customer.token(), post(customerMessages), "{\"message\":\"  I am at pickup  \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderType").value("CUSTOMER"))
                .andExpect(jsonPath("$.message").value("I am at pickup"));
        send(customer.token(), post(customerMessages), "{\"message\":\"   \"}")
                .andExpect(status().isBadRequest());
        send(customer.token(), post(customerMessages), "{\"message\":\"" + "x".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest());
        send(stranger.token(), get(customerMessages)).andExpect(status().isNotFound());
        send(assigned.token(), get(driverMessages)).andExpect(status().isNotFound());

        assign(orderId, assigned.driverId());
        send(otherDriver.token(), get(driverMessages)).andExpect(status().isNotFound());
        send(assigned.token(), get(driverMessages))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].senderType").value("CUSTOMER"));
        send(assigned.token(), post(driverMessages), "{\"message\":\"Driver accepted\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderType").value("DRIVER"));
        send(customer.token(), get(customerMessages))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].message").value("Driver accepted"));

        String code = body(send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk())).get("deliveryCode").asText();
        send(assigned.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        send(assigned.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + code + "\"}").andExpect(status().isOk());
        send(customer.token(), post(customerMessages), "{\"message\":\"This chat is closed\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void deliverLocksOutAfterFiveWrongCodes() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        String code = created.get("deliveryCode").asText();
        assign(orderId, driver.driverId());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());

        // Malformed codes fail validation and do not consume attempts.
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"123\"}").andExpect(status().isBadRequest());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"), "{}")
                .andExpect(status().isBadRequest());

        String wrong = wrongCode(code);
        for (int attempt = 0; attempt < 5; attempt++) {
            send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                    "{\"code\":\"" + wrong + "\"}").andExpect(status().isBadRequest());
        }
        // Even the correct code is refused once the attempt budget is spent.
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + code + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Too many wrong codes; contact support"));
        send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
    }

    @Test
    void customerRatingBoundsStateAndDuplicate() throws Exception {
        CustomerAccount customer = customer();
        long requested = createOrder(customer).get("id").asLong();
        send(customer.token(), post("/api/v1/go/orders/" + requested + "/rating"),
                "{\"rating\":5}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Only delivered orders can be rated"));

        DeliveredOrder delivered = deliveredOrder();
        String rating = "/api/v1/go/orders/" + delivered.orderId() + "/rating";
        send(delivered.customer().token(), post(rating), "{\"rating\":0}")
                .andExpect(status().isBadRequest());
        send(delivered.customer().token(), post(rating), "{\"rating\":6}")
                .andExpect(status().isBadRequest());
        send(delivered.customer().token(), post(rating), "{}")
                .andExpect(status().isBadRequest());
        send(delivered.customer().token(), post(rating), "{\"rating\":5}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(5));
        // Rating again conflicts and keeps the original rating.
        send(delivered.customer().token(), post(rating), "{\"rating\":3}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("This order is already rated"));
        send(delivered.customer().token(),
                get("/api/v1/go/orders/" + delivered.orderId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(5));
    }

    @Test
    void platformOrdersAndDriverTripsReturnPageMetadata() throws Exception {
        CustomerAccount customer = customer();
        createOrder(customer);
        createOrder(customer);
        JsonNode platformPage = body(send(owner(), get("/api/v1/platform/go/orders/page?page=0&size=1"))
                .andExpect(status().isOk()));
        assertEquals(1, platformPage.get("content").size());
        assertTrue(platformPage.get("totalElements").asLong() >= 2);
        assertTrue(platformPage.get("totalPages").asInt() >= 2);
        assertEquals(0, platformPage.get("number").asInt());
        assertEquals(1, platformPage.get("size").asInt());

        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        assign(orderId, driver.driverId());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + created.get("deliveryCode").asText() + "\"}")
                .andExpect(status().isOk());
        JsonNode trips = body(send(driver.token(), get("/api/v1/go/driver/trips?page=0&size=1"))
                .andExpect(status().isOk()));
        assertEquals(1, trips.get("content").size());
        assertEquals(orderId, trips.get("content").get(0).get("id").asLong());
        assertEquals(1, trips.get("totalElements").asLong());
        assertEquals(1, trips.get("size").asInt());
    }

    @Test
    void pageSizeIsClampedAndChatIsClosedAfterCancel() throws Exception {
        CustomerAccount customer = customer();
        long orderId = createOrder(customer).get("id").asLong();
        JsonNode big = body(send(owner(), get("/api/v1/platform/go/orders/page?page=0&size=100000"))
                .andExpect(status().isOk()));
        assertTrue(big.get("size").asInt() <= 100);
        JsonNode neg = body(send(owner(), get("/api/v1/platform/go/orders/page?page=-3&size=0"))
                .andExpect(status().isOk()));
        assertEquals(0, neg.get("number").asInt());
        assertTrue(neg.get("size").asInt() >= 1);

        send(customer.token(), post("/api/v1/go/orders/" + orderId + "/cancel")).andExpect(status().isOk());
        send(customer.token(), post("/api/v1/go/orders/" + orderId + "/messages"), "{\"message\":\"hi\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void platformOrdersPageSupportsSearchAndSort() throws Exception {
        CustomerAccount customer = customer();
        long first = createOrder(customer).get("id").asLong();
        long second = createOrder(customer).get("id").asLong();
        JsonNode byId = body(send(owner(), get("/api/v1/platform/go/orders/page?q=" + second))
                .andExpect(status().isOk()));
        boolean found = false;
        for (JsonNode o : byId.get("content")) if (o.get("id").asLong() == second) found = true;
        assertTrue(found);
        JsonNode none = body(send(owner(), get("/api/v1/platform/go/orders/page?q=zz-no-such-order-zz"))
                .andExpect(status().isOk()));
        assertEquals(0, none.get("totalElements").asLong());
        JsonNode wildcard = body(send(owner(), get("/api/v1/platform/go/orders/page?q=%25%25%25"))
                .andExpect(status().isOk()));
        assertEquals(0, wildcard.get("totalElements").asLong());
        JsonNode asc = body(send(owner(), get("/api/v1/platform/go/orders/page?sort=id,asc&size=100"))
                .andExpect(status().isOk()));
        assertTrue(asc.get("content").get(0).get("id").asLong() <= first);
        send(owner(), get("/api/v1/platform/go/orders/page?sort=password,asc")).andExpect(status().isOk());
        send(customer.token(), get("/api/v1/platform/go/orders/page?q=a")).andExpect(status().isForbidden());
    }

    @Test
    void driverRateCustomerAndEarnings() throws Exception {
        // A driver with no deliveries sees zeroes, not an error.
        DriverAccount idle = driver();
        JsonNode empty = body(send(idle.token(), get("/api/v1/go/driver/earnings"))
                .andExpect(status().isOk()));
        assertEquals(0, empty.get("trips").asInt());
        assertDecimal("0", empty.get("total"));
        assertTrue(empty.get("averageRating") == null || empty.get("averageRating").isNull());

        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        assign(orderId, driver.driverId());

        // Rating the customer before delivery is a state violation.
        String rateCustomer = "/api/v1/go/driver/jobs/" + orderId + "/rate-customer";
        send(driver.token(), post(rateCustomer), "{\"rating\":4}")
                .andExpect(status().isBadRequest());

        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + created.get("deliveryCode").asText() + "\"}")
                .andExpect(status().isOk());

        send(driver.token(), post(rateCustomer), "{\"rating\":0}")
                .andExpect(status().isBadRequest());
        send(driver.token(), post(rateCustomer), "{\"rating\":6}")
                .andExpect(status().isBadRequest());
        send(driver.token(), post(rateCustomer), "{\"rating\":4}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerRating").value(4));
        // The driver cannot overwrite their customer rating either.
        send(driver.token(), post(rateCustomer), "{\"rating\":2}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("You have already rated this customer"));
        send(customer.token(), get("/api/v1/go/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerRating").value(4));

        // Fare 40.00 at 10% commission: net 36, due 4 until settled.
        JsonNode earnings = body(send(driver.token(), get("/api/v1/go/driver/earnings"))
                .andExpect(status().isOk()));
        assertEquals(1, earnings.get("trips").asInt());
        assertDecimal("40.00", earnings.get("today"));
        assertDecimal("40.00", earnings.get("total"));
        assertDecimal("4.00", earnings.get("commission"));
        assertDecimal("36.00", earnings.get("net"));
        assertDecimal("0", earnings.get("settled"));
        assertDecimal("4.00", earnings.get("due"));
        assertEquals(1, earnings.get("recent").size());
        assertEquals(0, earnings.get("ratings").asInt());

        send(customer.token(), post("/api/v1/go/orders/" + orderId + "/rating"),
                "{\"rating\":5}").andExpect(status().isOk());
        earnings = body(send(driver.token(), get("/api/v1/go/driver/earnings"))
                .andExpect(status().isOk()));
        assertEquals(1, earnings.get("ratings").asInt());
        assertEquals(5.0, earnings.get("averageRating").asDouble(), 0.001);
    }

    // ------------------------------------------------------------- profile

    @Test
    void profileGetUpdateValidationAndEmailConflict() throws Exception {
        CustomerAccount customer = customer();
        CustomerAccount other = customer();

        send(customer.token(), get("/api/v1/go/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value(customer.phone()))
                .andExpect(jsonPath("$.email").value(customer.email()))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.places.length()").value(0));

        send(customer.token(), put("/api/v1/go/me"), "{\"fullName\":\" \"}")
                .andExpect(status().isBadRequest());
        send(customer.token(), put("/api/v1/go/me"),
                "{\"fullName\":\"Go Customer\",\"email\":\"not-an-email\"}")
                .andExpect(status().isBadRequest());
        // Another customer's email cannot be taken over.
        send(customer.token(), put("/api/v1/go/me"),
                "{\"fullName\":\"Go Customer\",\"email\":\"" + other.email() + "\"}")
                .andExpect(status().isConflict());

        String newEmail = "go-profile-" + SEQ.incrementAndGet() + "@example.test";
        send(customer.token(), put("/api/v1/go/me"), """
                {"fullName":"Go Customer","email":"%s","emergencyName":"Kin",
                 "emergencyPhone":"+919800011111"}""".formatted(newEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Go Customer"))
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.emergencyName").value("Kin"))
                .andExpect(jsonPath("$.complete").value(true));
        send(customer.token(), get("/api/v1/go/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Go Customer"))
                .andExpect(jsonPath("$.complete").value(true));
    }

    @Test
    void savedPlacesCrudIsolationAndLimit() throws Exception {
        CustomerAccount customer = customer();
        CustomerAccount stranger = customer();

        JsonNode profile = body(send(customer.token(), put("/api/v1/go/me/places"), """
                {"label":"Home","address":"1 Home Street","lat":18.5204,"lng":73.8567}""")
                .andExpect(status().isOk()));
        assertEquals(1, profile.get("places").size());
        long homeId = profile.get("places").get(0).get("id").asLong();

        // Saving the same label (any case) updates the place instead of duplicating it.
        profile = body(send(customer.token(), put("/api/v1/go/me/places"), """
                {"label":"home","address":"2 Moved Street","lat":18.53,"lng":73.85}""")
                .andExpect(status().isOk()));
        assertEquals(1, profile.get("places").size());
        assertEquals("2 Moved Street", profile.get("places").get(0).get("address").asText());

        profile = body(send(customer.token(), put("/api/v1/go/me/places"), """
                {"label":"Work","address":"9 Office Park","lat":18.54,"lng":73.84}""")
                .andExpect(status().isOk()));
        assertEquals(2, profile.get("places").size());

        // Validation: blank label/address and missing coordinates are rejected.
        send(customer.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"\",\"address\":\"X\",\"lat\":18.5,\"lng\":73.8}")
                .andExpect(status().isBadRequest());
        send(customer.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"Gym\",\"address\":\"X\",\"lng\":73.8}")
                .andExpect(status().isBadRequest());
        // Impossible coordinates are rejected.
        send(stranger.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"Nowhere\",\"address\":\"X\",\"lat\":999,\"lng\":-999}")
                .andExpect(status().isBadRequest());
        send(stranger.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"Nowhere\",\"address\":\"X\",\"lat\":18.5,\"lng\":-999}")
                .andExpect(status().isBadRequest());

        // Places are private: the stranger cannot see or delete the customer's.
        JsonNode strangerProfile = body(send(stranger.token(), get("/api/v1/go/me"))
                .andExpect(status().isOk()));
        assertEquals(0, strangerProfile.get("places").size());
        send(stranger.token(), delete("/api/v1/go/me/places/" + homeId))
                .andExpect(status().isNotFound());

        profile = body(send(customer.token(), delete("/api/v1/go/me/places/" + homeId))
                .andExpect(status().isOk()));
        assertEquals(1, profile.get("places").size());
        send(customer.token(), delete("/api/v1/go/me/places/" + homeId))
                .andExpect(status().isNotFound());
        send(customer.token(), delete("/api/v1/go/me/places/" + MISSING_ID))
                .andExpect(status().isNotFound());

        // At most ten places; updating an existing label still works at the cap.
        CustomerAccount hoarder = customer();
        for (int i = 1; i <= 10; i++) {
            send(hoarder.token(), put("/api/v1/go/me/places"),
                    "{\"label\":\"Place " + i + "\",\"address\":\"Street " + i
                            + "\",\"lat\":18.5,\"lng\":73.8}")
                    .andExpect(status().isOk());
        }
        send(hoarder.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"Place 11\",\"address\":\"Street 11\",\"lat\":18.5,\"lng\":73.8}")
                .andExpect(status().isConflict());
        send(hoarder.token(), put("/api/v1/go/me/places"),
                "{\"label\":\"Place 1\",\"address\":\"New Street 1\",\"lat\":18.5,\"lng\":73.8}")
                .andExpect(status().isOk());
    }

    // -------------------------------------------------------------- people

    @Test
    void platformCustomersSearchOrdersBlockAndUnblock() throws Exception {
        CustomerAccount customer = customer();
        long orderId = createOrder(customer).get("id").asLong();
        long customerId = customerId(customer.phone());

        JsonNode all = body(send(owner(), get("/api/v1/platform/go/customers"))
                .andExpect(status().isOk()));
        JsonNode row = findById(all, customerId);
        assertTrue(row != null, "customer should be listed for the platform");
        assertEquals(customer.phone(), row.get("phoneNumber").asText());
        assertTrue(row.get("active").asBoolean());
        assertEquals(1, row.get("orders").asInt());

        JsonNode filtered = body(send(owner(),
                get("/api/v1/platform/go/customers").param("q", customer.phone()))
                .andExpect(status().isOk()));
        assertEquals(1, filtered.size());
        assertEquals(customerId, filtered.get(0).get("id").asLong());
        JsonNode noMatch = body(send(owner(),
                get("/api/v1/platform/go/customers").param("q", "no-such-person-xyz"))
                .andExpect(status().isOk()));
        assertEquals(0, noMatch.size());

        JsonNode orders = body(send(owner(),
                get("/api/v1/platform/go/customers/" + customerId + "/orders"))
                .andExpect(status().isOk()));
        assertTrue(containsId(orders, orderId));
        assertEquals("REQUESTED", findById(orders, orderId).get("status").asText());
        send(owner(), get("/api/v1/platform/go/customers/" + MISSING_ID + "/orders"))
                .andExpect(status().isNotFound());

        // Blocking cuts the customer off immediately, even with a live token.
        send(owner(), post("/api/v1/platform/go/customers/" + customerId + "/block"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        send(customer.token(), post("/api/v1/go/orders"), orderBody("BIKE"))
                .andExpect(status().isUnauthorized());
        send(customer.token(), post("/api/v1/go/quote"), quoteBody())
                .andExpect(status().isUnauthorized());
        send(customer.token(), get("/api/v1/go/me")).andExpect(status().isUnauthorized());

        send(owner(), post("/api/v1/platform/go/customers/" + customerId + "/unblock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        send(customer.token(), post("/api/v1/go/orders"), orderBody("BIKE"))
                .andExpect(status().isCreated());

        send(owner(), post("/api/v1/platform/go/customers/" + MISSING_ID + "/block"))
                .andExpect(status().isNotFound());
        send(owner(), post("/api/v1/platform/go/customers/" + MISSING_ID + "/unblock"))
                .andExpect(status().isNotFound());
    }

    @Test
    void driverActivityAndSettlementValidation() throws Exception {
        DeliveredOrder delivered = deliveredOrder();
        long applicationId = seedApplication(delivered.driver().driverId(),
                GoDriverApplication.Status.APPROVED);
        String activity = "/api/v1/platform/go/driver-applications/" + applicationId + "/activity";
        String settlements =
                "/api/v1/platform/go/driver-applications/" + applicationId + "/settlements";

        JsonNode before = body(send(owner(), get(activity)).andExpect(status().isOk()));
        assertEquals(1, before.get("trips").asInt());
        assertEquals(1, before.get("delivered").asInt());
        assertEquals(0, before.get("cancelled").asInt());
        assertDecimal("40.00", before.get("earnings"));
        assertDecimal("4.00", before.get("commission"));
        assertDecimal("0", before.get("settled"));
        assertDecimal("4.00", before.get("due"));
        assertEquals(1, before.get("recent").size());

        // Settlement amount must be present and at least 0.01; reference is capped.
        send(owner(), post(settlements), "{\"amount\":0}").andExpect(status().isBadRequest());
        send(owner(), post(settlements), "{\"amount\":-5}").andExpect(status().isBadRequest());
        send(owner(), post(settlements), "{}").andExpect(status().isBadRequest());
        send(owner(), post(settlements),
                "{\"amount\":1,\"reference\":\"" + "x".repeat(101) + "\"}")
                .andExpect(status().isBadRequest());

        JsonNode after = body(send(owner(), post(settlements),
                "{\"amount\":1.50,\"reference\":\"UPI-1\",\"note\":\"Weekly payout\"}")
                .andExpect(status().isOk()));
        assertDecimal("1.50", after.get("settled"));
        assertDecimal("2.50", after.get("due"));
        assertEquals(1, after.get("settlements").size());
        assertEquals("UPI-1", after.get("settlements").get(0).get("reference").asText());

        // The driver sees the same settlement in their own earnings view.
        JsonNode earnings = body(send(delivered.driver().token(),
                get("/api/v1/go/driver/earnings")).andExpect(status().isOk()));
        assertDecimal("1.50", earnings.get("settled"));
        assertDecimal("2.50", earnings.get("due"));
        assertEquals(1, earnings.get("settlements").size());

        send(owner(), get("/api/v1/platform/go/driver-applications/" + MISSING_ID + "/activity"))
                .andExpect(status().isNotFound());
        send(owner(), post("/api/v1/platform/go/driver-applications/" + MISSING_ID + "/settlements"),
                "{\"amount\":1}").andExpect(status().isNotFound());

        // An application that was never approved has no activity and cannot be settled.
        long pendingId = seedApplication(null, GoDriverApplication.Status.SUBMITTED);
        JsonNode pending = body(send(owner(),
                get("/api/v1/platform/go/driver-applications/" + pendingId + "/activity"))
                .andExpect(status().isOk()));
        assertEquals(0, pending.get("trips").asInt());
        assertDecimal("0", pending.get("due"));
        send(owner(), post("/api/v1/platform/go/driver-applications/" + pendingId + "/settlements"),
                "{\"amount\":1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("This driver is not approved yet."));
    }

    @Test
    void settlementCannotExceedCommissionDue() throws Exception {
        DeliveredOrder delivered = deliveredOrder();
        long applicationId = seedApplication(delivered.driver().driverId(),
                GoDriverApplication.Status.APPROVED);
        String activity = "/api/v1/platform/go/driver-applications/" + applicationId + "/activity";
        String settlements =
                "/api/v1/platform/go/driver-applications/" + applicationId + "/settlements";
        // Fare 40.00 at 10% commission: due is exactly 4.00.
        send(owner(), post(settlements), "{\"amount\":4.01}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Settlement exceeds the commission due"));
        JsonNode unchanged = body(send(owner(), get(activity)).andExpect(status().isOk()));
        assertDecimal("0", unchanged.get("settled"));
        assertDecimal("4.00", unchanged.get("due"));
        assertEquals(0, unchanged.get("settlements").size());

        JsonNode partial = body(send(owner(), post(settlements),
                "{\"amount\":1.50,\"reference\":\"UPI-1\"}")
                .andExpect(status().isOk()));
        assertDecimal("2.50", partial.get("due"));
        // One cent over the remainder is still too much.
        send(owner(), post(settlements), "{\"amount\":2.51}")
                .andExpect(status().isBadRequest());
        JsonNode exact = body(send(owner(), post(settlements),
                "{\"amount\":2.50}").andExpect(status().isOk()));
        assertDecimal("4.00", exact.get("settled"));
        assertDecimal("0", exact.get("due"));
        assertEquals(2, exact.get("settlements").size());
        // Fully settled: any further settlement is rejected.
        send(owner(), post(settlements), "{\"amount\":0.01}")
                .andExpect(status().isBadRequest());

        // A driver with no deliveries owes nothing and cannot be settled.
        DriverAccount idle = driver();
        long idleApplication = seedApplication(idle.driverId(),
                GoDriverApplication.Status.APPROVED);
        send(owner(), post("/api/v1/platform/go/driver-applications/"
                + idleApplication + "/settlements"), "{\"amount\":0.01}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Settlement exceeds the commission due"));
    }


    @Test
    void concurrentRatingsExactlyOneWins() throws Exception {
        DeliveredOrder delivered = deliveredOrder();
        String rating = "/api/v1/go/orders/" + delivered.orderId() + "/rating";
        // Two ratings race; the order row lock serialises them, so exactly
        // one lands and the other conflicts instead of overwriting.
        List<Integer> statuses = concurrentStatuses(
                () -> send(delivered.customer().token(), post(rating), "{\"rating\":5}")
                        .andReturn().getResponse().getStatus(),
                () -> send(delivered.customer().token(), post(rating), "{\"rating\":3}")
                        .andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 409), statuses.stream().sorted().toList());
        int finalRating = body(send(delivered.customer().token(),
                get("/api/v1/go/orders/" + delivered.orderId()))
                .andExpect(status().isOk())).get("rating").asInt();
        assertTrue(finalRating == 5 || finalRating == 3);
    }

    @Test
    void concurrentSettlementsCannotOverSettle() throws Exception {
        DeliveredOrder delivered = deliveredOrder();
        long applicationId = seedApplication(delivered.driver().driverId(),
                GoDriverApplication.Status.APPROVED);
        String settlements =
                "/api/v1/platform/go/driver-applications/" + applicationId + "/settlements";
        String activity =
                "/api/v1/platform/go/driver-applications/" + applicationId + "/activity";
        // Due is exactly 4.00; two concurrent full settlements race and the
        // driver row lock ensures only one lands.
        List<Integer> statuses = concurrentStatuses(
                () -> send(owner(), post(settlements), "{\"amount\":4.00}")
                        .andReturn().getResponse().getStatus(),
                () -> send(owner(), post(settlements), "{\"amount\":4.00}")
                        .andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 400), statuses.stream().sorted().toList());
        JsonNode after = body(send(owner(), get(activity)).andExpect(status().isOk()));
        assertDecimal("4.00", after.get("settled"));
        assertDecimal("0", after.get("due"));
        assertEquals(1, after.get("settlements").size());
    }

    /** Runs both calls from a common start gate and returns their statuses. */
    private List<Integer> concurrentStatuses(Callable<Integer> first,
                                             Callable<Integer> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> gatedFirst = () -> { start.await(); return first.call(); };
            Callable<Integer> gatedSecond = () -> { start.await(); return second.call(); };
            Future<Integer> a = pool.submit(gatedFirst);
            Future<Integer> b = pool.submit(gatedSecond);
            start.countDown();
            return List.of(a.get(60, TimeUnit.SECONDS), b.get(60, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------------- seeding

    private record CustomerAccount(String token, String phone, String email) {}

    private record DriverAccount(String token, long driverId, String phone, String adminToken) {}

    private record DeliveredOrder(CustomerAccount customer, DriverAccount driver, long orderId) {}

    private String owner() {
        return jwtService.generateToken("platform:+919800000000");
    }

    /** Registers a Go customer and verifies the phone with the local OTP inbox. */
    private CustomerAccount customer() throws Exception {
        int seq = SEQ.incrementAndGet();
        String phone = "+9197%08d".formatted(seq);
        String email = "go-customer-" + seq + "@example.test";
        send(null, post("/api/v1/customer/auth/register"), """
                {"phoneNumber":"%s","email":"%s","password":"password123"}"""
                .formatted(phone, email)).andExpect(status().isCreated());
        String code = otpChallengeService.localInbox(phone).getFirst().code();
        String token = body(send(null, post("/api/v1/customer/auth/verify-phone"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(phone, code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER")))
                .get("accessToken").asText();
        return new CustomerAccount(token, phone, email);
    }

    /** Creates a company driver through the API and signs them in by phone code. */
    private DriverAccount driver() throws Exception {
        int seq = SEQ.incrementAndGet();
        String phone = "+9196%08d".formatted(seq);
        String admin = body(send(null, post("/api/v1/auth/register"), """
                {"companyName":"Go Fleet %1$d","companyEmail":"office-%1$d@fleet.test",
                 "companyPhone":"+1415555%2$04d","address":"Main Road","firstName":"Fleet",
                 "lastName":"Admin","email":"admin-%1$d@fleet.test","password":"password123"}"""
                .formatted(seq, seq % 10_000)).andExpect(status().isCreated()))
                .get("accessToken").asText();
        long driverId = body(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"GO-%d","firstName":"Dev","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"LIC-%d","licenseExpiryDate":"%s"}"""
                .formatted(seq, phone, seq, LocalDate.now().plusYears(1)))
                .andExpect(status().isCreated())).get("id").asLong();
        send(null, post("/api/v1/auth/driver/request-otp"),
                "{\"phoneNumber\":\"" + phone + "\"}").andExpect(status().isAccepted());
        String code = otpChallengeService.localInbox(phone).getFirst().code();
        String token = body(send(null, post("/api/v1/auth/driver/verify"),
                "{\"phoneNumber\":\"%s\",\"code\":\"%s\"}".formatted(phone, code))
                .andExpect(status().isOk())).get("accessToken").asText();
        return new DriverAccount(token, driverId, phone, admin);
    }

    private DeliveredOrder deliveredOrder() throws Exception {
        CustomerAccount customer = customer();
        DriverAccount driver = driver();
        JsonNode created = createOrder(customer);
        long orderId = created.get("id").asLong();
        assign(orderId, driver.driverId());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/pickup"))
                .andExpect(status().isOk());
        send(driver.token(), post("/api/v1/go/driver/jobs/" + orderId + "/deliver"),
                "{\"code\":\"" + created.get("deliveryCode").asText() + "\"}")
                .andExpect(status().isOk());
        return new DeliveredOrder(customer, driver, orderId);
    }

    /**
     * Links a driver to a Go application row. The full apply/approve flow
     * (documents, review) belongs to GoDriverApplicationController and is out
     * of scope here, so the approved-application fixture is seeded directly.
     */
    private long seedApplication(Long driverId, GoDriverApplication.Status status) {
        int seq = SEQ.incrementAndGet();
        GoDriverApplication application = new GoDriverApplication();
        application.setEmail("go-applicant-" + seq + "@example.test");
        application.setPhoneNumber("+9195%08d".formatted(seq));
        application.setPasswordHash("not-a-real-hash");
        application.setTokenHash("%064d".formatted(seq));
        application.setFullName("Dev Driver");
        application.setStatus(status);
        application.setDriverId(driverId);
        return driverApplications.save(application).getId();
    }

    private long customerId(String phone) throws Exception {
        JsonNode matches = body(send(owner(),
                get("/api/v1/platform/go/customers").param("q", phone))
                .andExpect(status().isOk()));
        assertEquals(1, matches.size());
        return matches.get(0).get("id").asLong();
    }

    private JsonNode createOrder(CustomerAccount customer) throws Exception {
        return body(send(customer.token(), post("/api/v1/go/orders"), orderBody("BIKE"))
                .andExpect(status().isCreated()));
    }

private void updateDriver(long driverId, java.util.function.Consumer<Driver> change) {
        Driver driver = driverRepository.findById(driverId).orElseThrow();
        change.accept(driver);
        driverRepository.save(driver);
    }

    private boolean hasNotification(String token, String title, long relatedId)
            throws Exception {
        return notificationMessage(token, title, relatedId) != null;
    }

    private String notificationMessage(String token, String title, long relatedId)
            throws Exception {
        JsonNode list = body(send(token, get("/api/v1/notifications"))
                .andExpect(status().isOk()));
        for (JsonNode notification : list) {
            if (title.equals(notification.get("title").asText())
                    && "GO_ORDER".equals(notification.get("relatedType").asText())
                    && notification.hasNonNull("relatedId")
                    && notification.get("relatedId").asLong() == relatedId) {
                return notification.get("message").asText();
            }
        }
        return null;
    }

    private void assign(long orderId, long driverId) throws Exception {
        send(owner(), post("/api/v1/platform/go/orders/" + orderId + "/assign"),
                "{\"driverId\":" + driverId + "}").andExpect(status().isOk());
    }

    private static String quoteBody() {
        return """
                {"pickupLat":18.5204,"pickupLng":73.8567,"dropLat":18.5314,"dropLng":73.8446}""";
    }

    private static String orderBody(String vehicleType) {
        return """
                {"vehicleType":"%s","pickupAddress":"Pickup Street","pickupLat":18.5204,
                 "pickupLng":73.8567,"dropAddress":"Drop Street","dropLat":18.5314,
                 "dropLng":73.8446,"itemDescription":"Documents",
                 "receiverName":"Ria Receiver","receiverPhone":"+919812345678"}"""
                .formatted(vehicleType);
    }

    private static String wrongCode(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    // -------------------------------------------------------------- helpers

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

    private static boolean containsId(JsonNode array, long id) {
        return findById(array, id) != null;
    }

    private static JsonNode findById(JsonNode array, long id) {
        for (JsonNode node : array) {
            if (node.hasNonNull("id") && node.get("id").asLong() == id) {
                return node;
            }
        }
        return null;
    }

    private static void assertDecimal(String expected, JsonNode actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual.decimalValue()),
                () -> "expected " + expected + " but was " + actual);
    }
}
