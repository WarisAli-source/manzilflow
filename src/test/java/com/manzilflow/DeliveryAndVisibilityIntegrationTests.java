package com.manzilflow;

import java.time.LocalDate;
import java.time.ZoneOffset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.security.service.JwtService;
import com.manzilflow.shipment.repository.ShipmentStatusHistoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:delivery;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class DeliveryAndVisibilityIntegrationTests {

    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ShipmentStatusHistoryRepository statusHistoryRepository;

    @Test
    void deliverySignatureTrackingPrivacyAndPendingBalance() throws Exception {
        String admin = register("Alpha", "alpha");
        String otherAdmin = register("Beta", "beta");
        String nextYear = LocalDate.now().plusYears(1).toString();

        long driverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"D1","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"+14155550100","licenseNumber":"L1",
                 "licenseExpiryDate":"%s"}""".formatted(nextYear)));
        long vehicleId = id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"V1","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"R1","insuranceExpiryDate":"%s"}""".formatted(nextYear)));
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"driver@alpha.test",
                 "password":"password123","role":"DRIVER","driverId":%d}""".formatted(driverId))
                .andExpect(status().isCreated());
        String driver = jwtService.generateToken("driver@alpha.test");

        JsonNode shipment = body(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane","customerPhone":"+14155550199",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""").andExpect(status().isCreated()));
        long shipmentId = shipment.get("id").asLong();
        String number = shipment.get("shipmentNumber").asText();
        String trackingToken = shipment.get("publicTrackingToken").asText();
        send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isOk());
        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT", "OUT_FOR_DELIVERY"}) {
            move(driver, shipmentId, next).andExpect(status().isOk());
        }

        send(driver, post("/api/v1/tracking/locations"), """
                {"shipmentId":%d,"latitude":19.07,"longitude":72.87}""".formatted(shipmentId))
                .andExpect(status().isOk());

        // With the tracking token anyone can read the status, but not where
        // the driver is; without it the sequential number alone 404s.
        mockMvc.perform(get("/api/v1/tracking/" + number))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/tracking/" + number).param("token", trackingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStatus").value("OUT_FOR_DELIVERY"))
                .andExpect(jsonPath("$.latestLocation").isEmpty())
                .andExpect(jsonPath("$.locationHistory").isEmpty());
        mockMvc.perform(get("/api/v1/tracking/" + number + "/locations"))
                .andExpect(status().isUnauthorized());
        send(admin, get("/api/v1/tracking/" + number + "/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        send(otherAdmin, get("/api/v1/tracking/" + number + "/locations"))
                .andExpect(status().isNotFound());

        upload(driver, shipmentId, "DELIVERY_PROOF").andExpect(status().isCreated());
        move(driver, shipmentId, "DELIVERED")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("A customer signature document is required"));
        upload(driver, shipmentId, "SIGNATURE").andExpect(status().isCreated());
        // With the signature present the request gets as far as the delivery code check.
        move(driver, shipmentId, "DELIVERED")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Valid delivery code required"));
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver has no account\"}")
                .andExpect(status().isOk());

        assertNotNull(statusHistoryRepository.findAll().getFirst().getCreatedAt());
        assertEquals("admin@alpha.test",
                statusHistoryRepository.findAll().getFirst().getCreatedBy());

        long invoiceId = id(send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":1000,"tax":180,"taxRate":18}"""
                .formatted(shipmentId, LocalDate.now(ZoneOffset.UTC))));
        send(admin, post("/api/v1/invoices/" + invoiceId + "/payments"), """
                {"amount":500,"paymentDate":"%s","paymentMethod":"CASH"}"""
                .formatted(LocalDate.now(ZoneOffset.UTC).minusDays(1)))
                .andExpect(status().is2xxSuccessful());
        JsonNode dashboard = body(send(admin, get("/api/v1/dashboard/admin")));
        assertEquals(680.0, dashboard.get("pendingPaymentAmount").asDouble(), 0.001);
        assertEquals(1180.0, dashboard.get("totalRevenue").asDouble(), 0.001);

        // Revoked tokens use an assigned identifier; the audit columns must still be filled.
        send(admin, post("/api/v1/auth/logout")).andExpect(status().isNoContent());
        send(admin, get("/api/v1/company")).andExpect(status().isUnauthorized());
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

    private ResultActions send(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request,
                               String content) throws Exception {
        return send(token, request.contentType("application/json").content(content));
    }

    private ResultActions move(String token, long shipmentId, String next) throws Exception {
        return send(token, patch("/api/v1/shipments/" + shipmentId + "/status"),
                "{\"status\":\"%s\"}".formatted(next));
    }

    private ResultActions upload(String token, long shipmentId, String type) throws Exception {
        return mockMvc.perform(multipart("/api/v1/shipments/" + shipmentId + "/documents")
                .file(new MockMultipartFile("file", "proof.png", "image/png", PNG))
                .param("documentType", type)
                .header("Authorization", "Bearer " + token));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long id(ResultActions result) throws Exception {
        return body(result.andExpect(status().is2xxSuccessful())).get("id").asLong();
    }
}
