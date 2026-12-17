package com.manzilflow;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.security.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Endpoint-level coverage for GrowthController and ExportImportController,
 * complementing GrowthFeaturesIntegrationTests (plan limits, one expiry, one
 * expense/profit row, over-limit statement, OPEN claim approve, driver CSV
 * import refused by plan, driver export line count). This class focuses on
 * the remaining endpoints plus auth, validation, tenant isolation and edges.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:growthexport;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class GrowthExportImportEndpointTests {

    private static final AtomicInteger SEQ = new AtomicInteger(1000);
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CustomerRepository customerRepository;

    // ------------------------------------------------------------------ auth

    @Test
    void unauthenticatedRequestsAreRejectedEverywhere() throws Exception {
        String[] reads = {"/api/v1/contacts", "/api/v1/expenses", "/api/v1/fleet/profit",
                "/api/v1/shifts/current", "/api/v1/earnings", "/api/v1/statements",
                "/api/v1/claims", "/api/v1/ratings", "/api/v1/expiries",
                "/api/v1/export/drivers"};
        for (String path : reads) {
            send(null, get(path)).andExpect(status().isUnauthorized());
        }
        send(null, post("/api/v1/contacts"), "{\"name\":\"A\",\"phone\":\"+14155550001\"}")
                .andExpect(status().isUnauthorized());
        send(null, put("/api/v1/contacts/1"), "{\"name\":\"A\",\"phone\":\"+14155550001\"}")
                .andExpect(status().isUnauthorized());
        send(null, delete("/api/v1/contacts/1")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/expenses"), "{}").andExpect(status().isUnauthorized());
        send(null, post("/api/v1/shifts/start")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/shifts/end")).andExpect(status().isUnauthorized());
        send(null, put("/api/v1/earnings/rate"), "{\"rate\":10}")
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/claims"), "{}").andExpect(status().isUnauthorized());
        send(null, patch("/api/v1/claims/1"), "{\"status\":\"APPROVED\"}")
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/customer/shipments/1/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/v1/import/drivers").file(csvFile("a,b\n")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/v1/import/vehicles").file(csvFile("a,b\n")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongRolesAreForbiddenButStaffRolesWork() throws Exception {
        String admin = register("roles");
        long driverId = createDriver(admin, "ROLE-D1", LocalDate.now().plusYears(1));
        createUser(admin, "driver@roles.test", "DRIVER", driverId);
        createUser(admin, "dispatch@roles.test", "DISPATCHER", null);
        String driver = jwtService.generateToken("driver@roles.test");
        String dispatcher = jwtService.generateToken("dispatch@roles.test");
        String customerPhone = phone();
        seedCustomer(customerPhone);
        String customer = jwtService.generateToken(customerPhone);

        // Drivers and customers get nothing from the staff surface.
        for (String token : new String[] {driver, customer}) {
            for (String path : new String[] {"/api/v1/contacts", "/api/v1/expenses",
                    "/api/v1/fleet/profit", "/api/v1/earnings", "/api/v1/statements",
                    "/api/v1/claims", "/api/v1/ratings", "/api/v1/expiries",
                    "/api/v1/export/drivers"}) {
                send(token, get(path)).andExpect(status().isForbidden());
            }
        }
        // Staff-only writes are closed to drivers too.
        send(driver, post("/api/v1/contacts"), "{\"name\":\"A\",\"phone\":\"+14155550002\"}")
                .andExpect(status().isForbidden());
        send(driver, post("/api/v1/claims"), "{}").andExpect(status().isForbidden());

        // Dispatcher is staff for reads/writes and export, but the admin-only
        // endpoints (trip rate, claim decision, both imports) stay closed.
        send(dispatcher, get("/api/v1/contacts")).andExpect(status().isOk());
        send(dispatcher, post("/api/v1/contacts"),
                "{\"name\":\"Disp Contact\",\"phone\":\"" + phone() + "\"}")
                .andExpect(status().isOk());
        send(dispatcher, get("/api/v1/export/vehicles")).andExpect(status().isOk());
        send(dispatcher, put("/api/v1/earnings/rate"), "{\"rate\":10}")
                .andExpect(status().isForbidden());
        send(dispatcher, patch("/api/v1/claims/1"), "{\"status\":\"APPROVED\"}")
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/v1/import/drivers").file(csvFile("h\n"))
                        .header("Authorization", "Bearer " + dispatcher))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/v1/import/vehicles").file(csvFile("h\n"))
                        .header("Authorization", "Bearer " + dispatcher))
                .andExpect(status().isForbidden());

        // Shifts belong to drivers and ratings to customers, not to admins.
        send(admin, post("/api/v1/shifts/start")).andExpect(status().isForbidden());
        send(admin, get("/api/v1/shifts/current")).andExpect(status().isForbidden());
        send(admin, post("/api/v1/customer/shipments/1/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isForbidden());
        send(driver, post("/api/v1/customer/shipments/1/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isForbidden());
    }

    @Test
    void freshCompanySeesEmptyListsEverywhere() throws Exception {
        String admin = register("empty");
        for (String path : new String[] {"/api/v1/contacts", "/api/v1/expenses",
                "/api/v1/fleet/profit", "/api/v1/earnings", "/api/v1/statements",
                "/api/v1/claims", "/api/v1/ratings", "/api/v1/expiries"}) {
            send(admin, get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }

    // -------------------------------------------------------------- contacts

    @Test
    void contactsCrudValidationAndTenantIsolation() throws Exception {
        String admin = register("contacts");
        String other = register("contacts-other");

        JsonNode zeta = body(send(admin, post("/api/v1/contacts"), """
                {"name":"Zeta Traders","phone":"%s","email":"zeta@example.test",
                 "pickupAddress":"1 Depot Road","deliveryAddress":"2 Market Street",
                 "creditLimit":5000}""".formatted(phone())).andExpect(status().isOk()));
        long zetaId = zeta.get("id").asLong();
        assertEquals("Zeta Traders", zeta.get("name").asText());
        assertEquals(5000.0, zeta.get("creditLimit").asDouble(), 0.001);
        send(admin, post("/api/v1/contacts"),
                "{\"name\":\"Alpha Stores\",\"phone\":\"" + phone() + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").isEmpty())
                .andExpect(jsonPath("$.creditLimit").isEmpty());

        // Listed by name, and only for the owning company.
        JsonNode list = body(send(admin, get("/api/v1/contacts")));
        assertEquals(2, list.size());
        assertEquals("Alpha Stores", list.get(0).get("name").asText());
        send(other, get("/api/v1/contacts")).andExpect(jsonPath("$.length()").value(0));

        // Update trims fields and can clear the credit limit.
        send(admin, put("/api/v1/contacts/" + zetaId), """
                {"name":"  Zeta Wholesale  ","phone":"%s","creditLimit":null}"""
                .formatted(zeta.get("phone").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Zeta Wholesale"))
                .andExpect(jsonPath("$.creditLimit").isEmpty());

        // Validation: name and phone required, credit limit not negative.
        send(admin, post("/api/v1/contacts"), "{\"name\":\"  \",\"phone\":\"+14155550003\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Name and phone are required"));
        send(admin, post("/api/v1/contacts"), "{\"name\":\"No Phone\"}")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/contacts"),
                "{\"name\":\"Neg\",\"phone\":\"" + phone() + "\",\"creditLimit\":-1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Credit limit cannot be negative"));

        // Unknown ids and another tenant's contact are indistinguishable 404s.
        send(admin, put("/api/v1/contacts/999999999"),
                "{\"name\":\"Ghost\",\"phone\":\"+14155550004\"}")
                .andExpect(status().isNotFound());
        send(other, put("/api/v1/contacts/" + zetaId),
                "{\"name\":\"Hijack\",\"phone\":\"+14155550005\"}")
                .andExpect(status().isNotFound());
        send(other, delete("/api/v1/contacts/" + zetaId)).andExpect(status().isNotFound());
        send(admin, delete("/api/v1/contacts/999999999")).andExpect(status().isNotFound());

        send(admin, delete("/api/v1/contacts/" + zetaId)).andExpect(status().isNoContent());
        send(admin, delete("/api/v1/contacts/" + zetaId)).andExpect(status().isNotFound());
        send(admin, get("/api/v1/contacts")).andExpect(jsonPath("$.length()").value(1));
    }

    // ------------------------------------------------------ expenses / profit

    @Test
    void expensesValidationListingAndTenantIsolation() throws Exception {
        String admin = register("expenses");
        String other = register("expenses-other");
        long vehicleId = createVehicle(admin, "EXP-V1", LocalDate.now().plusYears(1));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        send(admin, post("/api/v1/expenses"), """
                {"vehicleId":%d,"type":"service","amount":80,"date":"%s","notes":"  oil  "}"""
                .formatted(vehicleId, today.minusDays(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("SERVICE"))
                .andExpect(jsonPath("$.vehicleNumber").value("EXP-V1"))
                .andExpect(jsonPath("$.notes").value("oil"));
        send(admin, post("/api/v1/expenses"), """
                {"vehicleId":%d,"type":"FUEL","amount":120.50,"date":"%s"}"""
                .formatted(vehicleId, today)).andExpect(status().isOk());

        // Newest first.
        JsonNode list = body(send(admin, get("/api/v1/expenses")));
        assertEquals(2, list.size());
        assertEquals("FUEL", list.get(0).get("type").asText());
        assertEquals(120.5, list.get(0).get("amount").asDouble(), 0.001);
        send(other, get("/api/v1/expenses")).andExpect(jsonPath("$.length()").value(0));

        // Bad type, non-positive amount and missing date are 400s.
        for (String bad : new String[] {
                "{\"vehicleId\":%d,\"type\":\"PARKING\",\"amount\":10,\"date\":\"%s\"}",
                "{\"vehicleId\":%d,\"type\":\"FUEL\",\"amount\":0,\"date\":\"%s\"}",
                "{\"vehicleId\":%d,\"type\":\"FUEL\",\"amount\":-5,\"date\":\"%s\"}"}) {
            send(admin, post("/api/v1/expenses"), bad.formatted(vehicleId, today))
                    .andExpect(status().isBadRequest());
        }
        send(admin, post("/api/v1/expenses"),
                "{\"vehicleId\":%d,\"type\":\"FUEL\",\"amount\":10}".formatted(vehicleId))
                .andExpect(status().isBadRequest());

        // Unknown vehicle, and another tenant naming this vehicle, are 404s.
        send(admin, post("/api/v1/expenses"), """
                {"vehicleId":999999999,"type":"FUEL","amount":10,"date":"%s"}"""
                .formatted(today)).andExpect(status().isNotFound());
        send(other, post("/api/v1/expenses"), """
                {"vehicleId":%d,"type":"FUEL","amount":10,"date":"%s"}"""
                .formatted(vehicleId, today)).andExpect(status().isNotFound());
    }

    @Test
    void fleetProfitAggregatesInvoiceRevenueMinusExpenses() throws Exception {
        String admin = register("profit");
        String other = register("profit-other");
        long driverId = createDriver(admin, "PRO-D1", LocalDate.now().plusYears(1));
        long earningVehicle = createVehicle(admin, "PRO-V1", LocalDate.now().plusYears(1));
        long idleVehicle = createVehicle(admin, "PRO-V2", LocalDate.now().plusYears(1));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        long shipmentId = createShipment(admin, "Profit Customer", phone());
        assign(admin, shipmentId, driverId, earningVehicle);
        send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":1000,"tax":180}"""
                .formatted(shipmentId, today)).andExpect(status().isCreated());
        send(admin, post("/api/v1/expenses"), """
                {"vehicleId":%d,"type":"FUEL","amount":250,"date":"%s"}"""
                .formatted(earningVehicle, today)).andExpect(status().isOk());
        send(admin, post("/api/v1/expenses"), """
                {"vehicleId":%d,"type":"TOLL","amount":100,"date":"%s"}"""
                .formatted(idleVehicle, today)).andExpect(status().isOk());

        JsonNode profit = body(send(admin, get("/api/v1/fleet/profit")));
        assertEquals(2, profit.size());
        JsonNode earning = byId(profit, "vehicleId", earningVehicle);
        assertEquals(1180.0, earning.get("revenue").asDouble(), 0.001);
        assertEquals(250.0, earning.get("expenses").asDouble(), 0.001);
        assertEquals(930.0, earning.get("profit").asDouble(), 0.001);
        JsonNode idle = byId(profit, "vehicleId", idleVehicle);
        assertEquals(0.0, idle.get("revenue").asDouble(), 0.001);
        assertEquals(-100.0, idle.get("profit").asDouble(), 0.001);

        send(other, get("/api/v1/fleet/profit")).andExpect(jsonPath("$.length()").value(0));
    }

    // ------------------------------------------------------- shifts / earnings

    @Test
    void shiftLifecycleRejectsDoubleStartAndEndWithoutStart() throws Exception {
        String admin = register("shifts");
        long driverId = createDriver(admin, "SHI-D1", LocalDate.now().plusYears(1));
        createUser(admin, "driver@shifts.test", "DRIVER", driverId);
        String driver = jwtService.generateToken("driver@shifts.test");

        send(driver, get("/api/v1/shifts/current")).andExpect(status().isOk())
                .andExpect(jsonPath("$.onShift").value(false));
        send(driver, post("/api/v1/shifts/end")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No shift is in progress"));

        JsonNode started = body(send(driver, post("/api/v1/shifts/start"))
                .andExpect(status().isOk()));
        assertNotNull(started.get("startedAt"));
        assertTrue(started.get("endedAt").isNull());
        send(driver, get("/api/v1/shifts/current"))
                .andExpect(jsonPath("$.onShift").value(true));
        send(driver, post("/api/v1/shifts/start")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("You already have a shift in progress"));

        JsonNode ended = body(send(driver, post("/api/v1/shifts/end"))
                .andExpect(status().isOk()));
        assertEquals(started.get("id").asLong(), ended.get("id").asLong());
        assertTrue(!ended.get("endedAt").isNull());
        send(driver, post("/api/v1/shifts/end")).andExpect(status().isBadRequest());
        send(driver, get("/api/v1/shifts/current"))
                .andExpect(jsonPath("$.onShift").value(false));

        // A fresh shift can start after the previous one ended.
        send(driver, post("/api/v1/shifts/start")).andExpect(status().isOk());
        send(driver, post("/api/v1/shifts/end")).andExpect(status().isOk());
    }

    @Test
    void earningsReflectTripRateDeliveredTripsAndMonthFilter() throws Exception {
        String admin = register("earnings");
        long driverId = createDriver(admin, "EAR-D1", LocalDate.now().plusYears(1));
        long vehicleId = createVehicle(admin, "EAR-V1", LocalDate.now().plusYears(1));
        createUser(admin, "driver@earnings.test", "DRIVER", driverId);
        String driver = jwtService.generateToken("driver@earnings.test");

        send(admin, put("/api/v1/earnings/rate"), "{\"rate\":-1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Rate cannot be negative"));
        send(admin, put("/api/v1/earnings/rate"), "{\"rate\":250}")
                .andExpect(status().isNoContent());

        long shipmentId = createShipment(admin, "Earnings Customer", phone());
        assign(admin, shipmentId, driverId, vehicleId);
        deliver(admin, driver, shipmentId);
        send(driver, post("/api/v1/shifts/start")).andExpect(status().isOk());
        send(driver, post("/api/v1/shifts/end")).andExpect(status().isOk());

        String month = YearMonth.now(ZoneOffset.UTC).toString();
        JsonNode row = byId(body(send(admin, get("/api/v1/earnings?month=" + month))),
                "driverId", driverId);
        assertEquals(1, row.get("shifts").asLong());
        assertEquals(1, row.get("deliveredTrips").asLong());
        assertEquals(250.0, row.get("earnings").asDouble(), 0.001);

        // A month with no activity reports zeroes, not an error.
        JsonNode old = byId(body(send(admin, get("/api/v1/earnings?month=2020-01"))),
                "driverId", driverId);
        assertEquals(0, old.get("deliveredTrips").asLong());
        assertEquals(0.0, old.get("earnings").asDouble(), 0.001);

        // Clearing the rate (null) is accepted and zeroes future earnings.
        send(admin, put("/api/v1/earnings/rate"), "{}").andExpect(status().isNoContent());
        JsonNode cleared = byId(body(send(admin, get("/api/v1/earnings?month=" + month))),
                "driverId", driverId);
        assertEquals(0.0, cleared.get("earnings").asDouble(), 0.001);
    }

    // ------------------------------------------------------------- statements

    @Test
    void statementsGroupByCustomerApplyPaymentsAndMonthFilter() throws Exception {
        String admin = register("statements");
        String other = register("statements-other");
        String customerPhone = phone();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        send(admin, post("/api/v1/contacts"),
                "{\"name\":\"Stmt Customer\",\"phone\":\"" + customerPhone
                        + "\",\"creditLimit\":1000}").andExpect(status().isOk());

        long first = createShipment(admin, "Stmt Customer", customerPhone);
        long second = createShipment(admin, "Stmt Customer", customerPhone);
        long firstInvoice = id(send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100}"""
                .formatted(first, today.withDayOfMonth(1))));
        send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":200}"""
                .formatted(second, today.withDayOfMonth(1)))
                .andExpect(status().isCreated());
        send(admin, post("/api/v1/invoices/" + firstInvoice + "/payments"), """
                {"amount":100,"paymentDate":"%s","paymentMethod":"CASH"}""".formatted(today))
                .andExpect(status().is2xxSuccessful());

        // Last month's invoice for a customer with no saved contact.
        LocalDate lastMonth = today.minusMonths(1).withDayOfMonth(15);
        long oldShipment = createShipment(admin, "Old Customer", phone());
        send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":50}"""
                .formatted(oldShipment, lastMonth)).andExpect(status().isCreated());

        JsonNode current = body(send(admin,
                get("/api/v1/statements?month=" + YearMonth.from(today))));
        assertEquals(1, current.size());
        JsonNode row = current.get(0);
        assertEquals(customerPhone, row.get("customerPhone").asText());
        assertEquals(2, row.get("invoices").asLong());
        assertEquals(300.0, row.get("billed").asDouble(), 0.001);
        assertEquals(100.0, row.get("paid").asDouble(), 0.001);
        assertEquals(200.0, row.get("balance").asDouble(), 0.001);
        assertEquals(1000.0, row.get("creditLimit").asDouble(), 0.001);
        assertEquals(false, row.get("overLimit").asBoolean());

        JsonNode previous = body(send(admin,
                get("/api/v1/statements?month=" + YearMonth.from(lastMonth))));
        assertEquals(1, previous.size());
        assertEquals(50.0, previous.get(0).get("balance").asDouble(), 0.001);
        assertTrue(previous.get(0).get("creditLimit").isNull());
        assertEquals(false, previous.get(0).get("overLimit").asBoolean());

        send(other, get("/api/v1/statements?month=" + YearMonth.from(today)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ----------------------------------------------------------------- claims

    @Test
    void claimValidationAndStatusTransitions() throws Exception {
        String admin = register("claims");
        String other = register("claims-other");
        long shipmentId = createShipment(admin, "Claim Customer", phone());

        // Validation on open.
        for (String bad : new String[] {
                "{\"shipmentId\":%d,\"type\":\"THEFT\",\"description\":\"x\",\"claimedAmount\":10}",
                "{\"shipmentId\":%d,\"type\":\"DAMAGE\",\"description\":\" \",\"claimedAmount\":10}",
                "{\"shipmentId\":%d,\"type\":\"DAMAGE\",\"description\":\"x\",\"claimedAmount\":0}",
                "{\"shipmentId\":%d,\"type\":\"DAMAGE\",\"description\":\"x\"}"}) {
            send(admin, post("/api/v1/claims"), bad.formatted(shipmentId))
                    .andExpect(status().isBadRequest());
        }
        send(admin, post("/api/v1/claims"), """
                {"shipmentId":999999999,"type":"DAMAGE","description":"x","claimedAmount":10}""")
                .andExpect(status().isNotFound());
        send(other, post("/api/v1/claims"), """
                {"shipmentId":%d,"type":"DAMAGE","description":"x","claimedAmount":10}"""
                .formatted(shipmentId)).andExpect(status().isNotFound());

        // OPEN -> REJECTED is terminal.
        long rejectedId = id(send(admin, post("/api/v1/claims"), """
                {"shipmentId":%d,"type":"loss","description":"Parcel lost","claimedAmount":80}"""
                .formatted(shipmentId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("LOSS"))
                .andExpect(jsonPath("$.status").value("OPEN")));
        send(admin, patch("/api/v1/claims/" + rejectedId),
                "{\"status\":\"REJECTED\",\"note\":\"No evidence\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.resolutionNote").value("No evidence"));
        send(admin, patch("/api/v1/claims/" + rejectedId),
                "{\"status\":\"APPROVED\",\"approvedAmount\":10}")
                .andExpect(status().isBadRequest());

        // OPEN -> APPROVED requires a sane approved amount, then -> REFUNDED.
        long claimId = id(send(admin, post("/api/v1/claims"), """
                {"shipmentId":%d,"type":"DAMAGE","description":"Dented","claimedAmount":50}"""
                .formatted(shipmentId)));
        for (String bad : new String[] {
                "{\"status\":\"APPROVED\"}",
                "{\"status\":\"APPROVED\",\"approvedAmount\":0}",
                "{\"status\":\"APPROVED\",\"approvedAmount\":51}",
                "{\"status\":\"OPEN\"}",
                "{\"status\":\"MAYBE\"}"}) {
            send(admin, patch("/api/v1/claims/" + claimId), bad)
                    .andExpect(status().isBadRequest());
        }
        send(admin, patch("/api/v1/claims/" + claimId),
                "{\"status\":\"approved\",\"approvedAmount\":40,\"note\":\"Partial\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedAmount").value(40));
        send(admin, patch("/api/v1/claims/" + claimId), "{\"status\":\"REJECTED\"}")
                .andExpect(status().isBadRequest());
        send(admin, patch("/api/v1/claims/" + claimId), "{\"status\":\"REFUNDED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
        send(admin, patch("/api/v1/claims/" + claimId), "{\"status\":\"REFUNDED\"}")
                .andExpect(status().isBadRequest());

        // Listing is tenant-scoped; unknown / foreign claim ids are 404.
        JsonNode claims = body(send(admin, get("/api/v1/claims")));
        assertEquals(2, claims.size());
        assertEquals(shipmentId, claims.get(0).get("shipmentId").asLong());
        send(other, get("/api/v1/claims")).andExpect(jsonPath("$.length()").value(0));
        send(admin, patch("/api/v1/claims/999999999"), "{\"status\":\"REJECTED\"}")
                .andExpect(status().isNotFound());
        send(other, patch("/api/v1/claims/" + claimId), "{\"status\":\"REJECTED\"}")
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- ratings

    @Test
    void ratingBoundsDuplicateOwnershipAndAggregates() throws Exception {
        String admin = register("ratings");
        String other = register("ratings-other");
        long driverId = createDriver(admin, "RAT-D1", LocalDate.now().plusYears(1));
        long vehicleId = createVehicle(admin, "RAT-V1", LocalDate.now().plusYears(1));
        createUser(admin, "driver@ratings.test", "DRIVER", driverId);
        String driver = jwtService.generateToken("driver@ratings.test");
        String customerPhone = phone();
        seedCustomer(customerPhone);
        String customer = jwtService.generateToken(customerPhone);
        String strangerPhone = phone();
        seedCustomer(strangerPhone);
        String stranger = jwtService.generateToken(strangerPhone);

        long shipmentId = createShipment(admin, "Rating Customer", customerPhone);
        assign(admin, shipmentId, driverId, vehicleId);

        // Not delivered yet, unknown id, and someone else's shipment.
        send(customer, post("/api/v1/customer/shipments/" + shipmentId + "/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("You can rate a shipment after it is delivered"));
        send(customer, post("/api/v1/customer/shipments/999999999/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isNotFound());
        deliver(admin, driver, shipmentId);
        send(stranger, post("/api/v1/customer/shipments/" + shipmentId + "/rating"),
                "{\"driverStars\":5,\"deliveryStars\":5}")
                .andExpect(status().isNotFound());

        // Star bounds on both fields (checked before the first rating lands).
        for (String bad : new String[] {
                "{\"driverStars\":0,\"deliveryStars\":5}",
                "{\"driverStars\":6,\"deliveryStars\":5}",
                "{\"driverStars\":-1,\"deliveryStars\":5}",
                "{\"driverStars\":5,\"deliveryStars\":0}",
                "{\"driverStars\":5,\"deliveryStars\":6}"}) {
            send(customer, post("/api/v1/customer/shipments/" + shipmentId + "/rating"), bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("Stars must be between 1 and 5"));
        }

        send(customer, post("/api/v1/customer/shipments/" + shipmentId + "/rating"),
                "{\"driverStars\":5,\"deliveryStars\":4,\"comment\":\"Great\"}")
                .andExpect(status().isCreated());
        // Duplicate rating conflicts, even with otherwise-invalid stars.
        send(customer, post("/api/v1/customer/shipments/" + shipmentId + "/rating"),
                "{\"driverStars\":5,\"deliveryStars\":4}")
                .andExpect(status().isConflict());
        send(customer, post("/api/v1/customer/shipments/" + shipmentId + "/rating"),
                "{\"driverStars\":0,\"deliveryStars\":0}")
                .andExpect(status().isConflict());

        // A second delivered shipment feeds the same driver's averages.
        long secondId = createShipment(admin, "Rating Customer", customerPhone);
        assign(admin, secondId, driverId, vehicleId);
        deliver(admin, driver, secondId);
        send(customer, post("/api/v1/customer/shipments/" + secondId + "/rating"),
                "{\"driverStars\":3,\"deliveryStars\":5}")
                .andExpect(status().isCreated());

        JsonNode ratings = body(send(admin, get("/api/v1/ratings")));
        assertEquals(1, ratings.size());
        JsonNode row = ratings.get(0);
        assertEquals(driverId, row.get("driverId").asLong());
        assertEquals(2, row.get("ratings").asLong());
        assertEquals(4.0, row.get("averageDriverStars").asDouble(), 0.001);
        assertEquals(4.5, row.get("averageDeliveryStars").asDouble(), 0.001);
        send(other, get("/api/v1/ratings")).andExpect(jsonPath("$.length()").value(0));
    }

    // --------------------------------------------------------------- expiries

    @Test
    void expiriesWindowClampingKindsAndSorting() throws Exception {
        String admin = register("expiries");
        String other = register("expiries-other");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        createDriver(admin, "EXP-SOON", today.plusDays(10));
        createDriver(admin, "EXP-FAR", today.plusDays(400));
        createDriver(admin, "EXP-GONE", today.minusDays(1));
        createVehicle(admin, "EXP-VSOON", today.plusDays(5));
        createVehicle(admin, "EXP-VFAR", today.plusYears(2));

        // Default 30-day window: expired and soon, sorted by days left.
        JsonNode list = body(send(admin, get("/api/v1/expiries")));
        assertEquals(3, list.size());
        assertEquals("DRIVER", list.get(0).get("kind").asText());
        assertEquals(-1, list.get(0).get("daysLeft").asLong());
        assertEquals("Licence", list.get(0).get("field").asText());
        assertEquals("VEHICLE", list.get(1).get("kind").asText());
        assertEquals(5, list.get(1).get("daysLeft").asLong());
        assertEquals("Insurance", list.get(1).get("field").asText());
        assertEquals(10, list.get(2).get("daysLeft").asLong());

        // Narrow window keeps only the already-expired licence.
        JsonNode narrow = body(send(admin, get("/api/v1/expiries?days=3")));
        assertEquals(1, narrow.size());
        // days is clamped into [1, 365]: 0 behaves like 1, huge values cap at
        // a year so the +400-day licence stays excluded.
        assertEquals(1, body(send(admin, get("/api/v1/expiries?days=0"))).size());
        assertEquals(3, body(send(admin, get("/api/v1/expiries?days=9999"))).size());
        send(admin, get("/api/v1/expiries?days=abc")).andExpect(status().isBadRequest());

        send(other, get("/api/v1/expiries")).andExpect(jsonPath("$.length()").value(0));
    }

    // ----------------------------------------------------------------- export

    @Test
    void exportAllKindsHeadersFormulaEscapingAndUnknownKind() throws Exception {
        String admin = register("export");
        String other = register("export-other");
        long driverId = createDriver(admin, "OUT-D1", LocalDate.now().plusYears(1));
        long vehicleId = createVehicle(admin, "OUT-V1", LocalDate.now().plusYears(1));
        long shipmentId = createShipment(admin, "=2+2", phone());
        assign(admin, shipmentId, driverId, vehicleId);
        String invoiceNumber = body(send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100}"""
                .formatted(shipmentId, LocalDate.now(ZoneOffset.UTC))))
                .get("invoiceNumber").asText();

        createDriver(admin, "=OUT-D2", LocalDate.now().plusYears(1));
        createVehicle(admin, "@OUT-V2", LocalDate.now().plusYears(1));
        String shipments = exportCsv(admin, "shipments");
        assertTrue(shipments.contains("\"Shipment\",\"Status\",\"Customer\""), shipments);
        // A leading '=' in a non-first column is neutralised for Excel.
        assertTrue(shipments.contains("\"'=2+2\""), shipments);
        assertTrue(exportCsv(admin, "drivers").contains("\"OUT-D1\""));
        assertTrue(exportCsv(admin, "vehicles").contains("\"OUT-V1\""));
        // Formula-leading first columns (driver code, vehicle number) are escaped too.
        assertTrue(exportCsv(admin, "drivers").contains("\"'=OUT-D2\""), exportCsv(admin, "drivers"));
        assertTrue(exportCsv(admin, "vehicles").contains("\"'@OUT-V2\""), exportCsv(admin, "vehicles"));
        assertTrue(exportCsv(admin, "invoices").contains("\"" + invoiceNumber + "\""));

        // UTF-8 BOM so Excel detects the encoding.
        byte[] bytes = send(admin, get("/api/v1/export/drivers"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition",
                        containsString("attachment; filename=\"drivers.csv\"")))
                .andReturn().getResponse().getContentAsByteArray();
        assertEquals((byte) 0xEF, bytes[0]);
        assertEquals((byte) 0xBB, bytes[1]);
        assertEquals((byte) 0xBF, bytes[2]);

        // Unknown kinds (including wrong case) are a 400, not an empty file.
        send(admin, get("/api/v1/export/contacts")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unknown export"));
        send(admin, get("/api/v1/export/Drivers")).andExpect(status().isBadRequest());

        // Another tenant exports only the header row.
        String foreign = exportCsv(other, "drivers");
        assertEquals(1, foreign.trim().split("\n").length);
        assertTrue(!foreign.contains("OUT-D1"));
    }

    // ----------------------------------------------------------------- import

    @Test
    void importDriversSuccessDuplicatesMalformedAndLimits() throws Exception {
        String admin = register("import-drivers");
        String expiry = LocalDate.now().plusYears(1).toString();
        String csv = "code,first,last,phone,licence,expiry\n"
                + "IMP-D1,Ada,One," + phone() + ",LIC1," + expiry + "\n"
                + "IMP-D2,\"A,na\",Two," + phone() + ",LIC2," + expiry + "\n"
                + "\n"
                + "IMP-D1,Dup,Code," + phone() + ",LIC3," + expiry + "\n"
                + "IMP-D3,Short,Row\n"
                + "IMP-D4,Bad,Date," + phone() + ",LIC4,31-12-2027\n";
        JsonNode result = body(importCsv(admin, "/api/v1/import/drivers", csv)
                .andExpect(status().isOk()));
        assertEquals(2, result.get("imported").asInt());
        assertEquals(3, result.get("errors").size());
        String errors = result.get("errors").toString();
        assertTrue(errors.contains("Row 5"), errors);
        assertTrue(errors.contains("Row 6"), errors);
        assertTrue(errors.contains("Row 7"), errors);

        // Imported rows are really there, quoted comma and all.
        String exported = exportCsv(admin, "drivers");
        assertTrue(exported.contains("\"IMP-D1\""), exported);
        assertTrue(exported.contains("\"A,na\""), exported);
        assertTrue(!exported.contains("IMP-D4"), exported);

        // Header-only imports nothing; an empty file is rejected outright.
        JsonNode headerOnly = body(importCsv(admin, "/api/v1/import/drivers",
                "code,first,last,phone,licence,expiry\n").andExpect(status().isOk()));
        assertEquals(0, headerOnly.get("imported").asInt());
        assertEquals(0, headerOnly.get("errors").size());
        importCsv(admin, "/api/v1/import/drivers", "").andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/api/v1/import/drivers")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());

        // More than 500 data rows is rejected before anything is imported.
        StringBuilder big = new StringBuilder("code,first,last,phone,licence,expiry\n");
        for (int i = 0; i < 501; i++) {
            big.append("BULK-").append(i).append(",A,B,").append(phone())
                    .append(",LIC,").append(expiry).append('\n');
        }
        importCsv(admin, "/api/v1/import/drivers", big.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Import at most 500 rows at a time"));
        assertTrue(!exportCsv(admin, "drivers").contains("BULK-0"));
    }

    @Test
    void importVehiclesSuccessDuplicatesAndMalformedRows() throws Exception {
        String admin = register("import-vehicles");
        String expiry = LocalDate.now().plusYears(1).toString();
        String csv = "number,type,capacity,registration,expiry\n"
                + "IMP-V1,Van,500,REG1," + expiry + "\n"
                // Bean validation applies on import too: negative and zero
                // capacity rows are rejected as per-row errors.
                + "IMP-V2,Van,-5,REG2," + expiry + "\n"
                + "IMP-V5,Van,0,REG5," + expiry + "\n"
                + "IMP-V1,Van,500,REG3," + expiry + "\n"
                + "IMP-V3,Van,heavy,REG4," + expiry + "\n"
                + "IMP-V4,Van,500,," + expiry + "\n";
        JsonNode result = body(importCsv(admin, "/api/v1/import/vehicles", csv)
                .andExpect(status().isOk()));
        assertEquals(1, result.get("imported").asInt());
        assertEquals(5, result.get("errors").size());
        assertTrue(result.get("errors").toString().contains("capacity"),
                result.get("errors").toString());

        String exported = exportCsv(admin, "vehicles");
        assertTrue(exported.contains("\"IMP-V1\""), exported);
        assertTrue(!exported.contains("IMP-V2"), exported);
        assertTrue(!exported.contains("IMP-V5"), exported);
        assertTrue(!exported.contains("IMP-V3"), exported);

        importCsv(admin, "/api/v1/import/vehicles", "").andExpect(status().isBadRequest());
        JsonNode headerOnly = body(importCsv(admin, "/api/v1/import/vehicles",
                "number,type,capacity,registration,expiry\n").andExpect(status().isOk()));
        assertEquals(0, headerOnly.get("imported").asInt());
    }

    // ---------------------------------------------------------------- helpers

    private String register(String slug) throws Exception {
        int seq = SEQ.incrementAndGet();
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content("""
                                {"companyName":"%1$s","companyEmail":"office@%2$s.test",
                                 "companyPhone":"+1234%3$06d","address":"Main Road",
                                 "firstName":"Ada","lastName":"Admin",
                                 "email":"admin@%2$s.test","password":"password123"}"""
                                .formatted(slug, slug, seq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private String phone() {
        return "+1415555%04d".formatted(SEQ.incrementAndGet() % 10000);
    }

    private long createDriver(String admin, String code, LocalDate licenceExpiry)
            throws Exception {
        return id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"%s","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"LIC-%s","licenseExpiryDate":"%s"}"""
                .formatted(code, phone(), code, licenceExpiry))
                .andExpect(status().isCreated()));
    }

    private long createVehicle(String admin, String number, LocalDate insuranceExpiry)
            throws Exception {
        return id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"%s","vehicleType":"Van","capacity":500,
                 "registrationNumber":"REG-%s","insuranceExpiryDate":"%s"}"""
                .formatted(number, number, insuranceExpiry))
                .andExpect(status().isCreated()));
    }

    private void createUser(String admin, String email, String role, Long driverId)
            throws Exception {
        send(admin, post("/api/v1/users"), """
                {"firstName":"Team","lastName":"Member","email":"%s",
                 "password":"password123","role":"%s","driverId":%s}"""
                .formatted(email, role, driverId)).andExpect(status().isCreated());
    }

    /** A verified customer account, as phone verification would leave it. */
    private void seedCustomer(String phoneNumber) {
        Customer customer = new Customer();
        customer.setPhoneNumber(phoneNumber);
        customer.setPasswordHash("$2a$10$seededseededseededseededseededseededseededseededse");
        customer.setPhoneVerified(true);
        customer.setActive(true);
        customerRepository.save(customer);
    }

    private long createShipment(String admin, String customerName, String customerPhone)
            throws Exception {
        return id(send(admin, post("/api/v1/shipments"), """
                {"customerName":"%s","customerPhone":"%s",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""".formatted(customerName, customerPhone))
                .andExpect(status().isCreated()));
    }

    private void assign(String admin, long shipmentId, long driverId, long vehicleId)
            throws Exception {
        send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isOk());
    }

    /** Drives a shipment to DELIVERED via proof upload + admin exception. */
    private void deliver(String admin, String driver, long shipmentId) throws Exception {
        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT",
                "OUT_FOR_DELIVERY"}) {
            send(driver, patch("/api/v1/shipments/" + shipmentId + "/status"),
                    "{\"status\":\"%s\"}".formatted(next)).andExpect(status().isOk());
        }
        mockMvc.perform(multipart("/api/v1/shipments/" + shipmentId + "/documents")
                        .file(new MockMultipartFile("file", "proof.png", "image/png", PNG))
                        .param("documentType", "DELIVERY_PROOF")
                        .header("Authorization", "Bearer " + driver))
                .andExpect(status().isCreated());
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver confirmed by phone\"}")
                .andExpect(status().isOk());
    }

    private String exportCsv(String token, String kind) throws Exception {
        return send(token, get("/api/v1/export/" + kind)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions importCsv(String token, String path, String content)
            throws Exception {
        return mockMvc.perform(multipart(path).file(csvFile(content))
                .header("Authorization", "Bearer " + token));
    }

    private MockMultipartFile csvFile(String content) {
        return new MockMultipartFile("file", "import.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private JsonNode byId(JsonNode array, String field, long value) {
        for (JsonNode node : array) {
            if (node.get(field).asLong() == value) {
                return node;
            }
        }
        throw new AssertionError("No row with " + field + "=" + value + " in " + array);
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
