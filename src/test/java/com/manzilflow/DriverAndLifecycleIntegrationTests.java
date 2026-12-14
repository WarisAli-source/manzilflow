package com.manzilflow;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.customer.service.OtpChallengeService;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:driverlogin;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.otp.local-inbox.store-plain-text=true"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class DriverAndLifecycleIntegrationTests {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpChallengeService otpChallengeService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Its PostgreSQL upsert does not run on H2.
    @MockitoBean
    private LoginSecurityService loginSecurityService;

    @Test
    void driverSignsInByPhoneAndOnlyHearsAboutOwnWork() throws Exception {
        String admin = body(send(null, post("/api/v1/auth/register"), """
                {"companyName":"Delta","companyEmail":"office@delta.test",
                 "companyPhone":"+123456780","address":"Main Road","firstName":"Del",
                 "lastName":"Admin","email":"admin@delta.test","password":"password123"}""")
                .andExpect(status().isCreated())).get("accessToken").asText();
        LocalDate nextYear = LocalDate.now().plusYears(1);
        String driverJson = """
                {"driverCode":"%s","firstName":"Ravi","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"L1","licenseExpiryDate":"%s"}""";
        long driverId = body(send(admin, post("/api/v1/drivers"),
                driverJson.formatted("D1", "98765 43210", nextYear))
                .andExpect(status().isCreated())).get("id").asLong();
        send(admin, post("/api/v1/drivers"), driverJson.formatted("D2", "+919876543210", nextYear))
                .andExpect(status().isBadRequest());
        long vehicleId = body(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"V1","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"R1","insuranceExpiryDate":"%s"}""".formatted(nextYear))
                .andExpect(status().isCreated())).get("id").asLong();

        send(null, post("/api/v1/auth/driver/request-otp"), "{\"phoneNumber\":\"9876543210\"}")
                .andExpect(status().isAccepted());
        String code = otpChallengeService.localInbox("+919876543210").getFirst().code();
        String driver = body(send(null, post("/api/v1/auth/driver/verify"),
                "{\"phoneNumber\":\"9876543210\",\"code\":\"%s\"}".formatted(code))
                .andExpect(status().isOk())).get("accessToken").asText();
        send(null, post("/api/v1/auth/driver/verify"),
                "{\"phoneNumber\":\"9876543210\",\"code\":\"%s\"}".formatted(code))
                .andExpect(status().isUnauthorized());
        assertEquals(List.of("Welcome to the team"), titles(driver));

        long shipmentId = body(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Cee","customerPhone":"+919800011111","pickupAddress":"A",
                 "deliveryAddress":"B","weight":5}""")
                .andExpect(status().isCreated())).get("id").asLong();
        String shipment = "/api/v1/shipments/" + shipmentId;
        send(admin, post(shipment + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isOk());
        send(driver, patch(shipment + "/status"), "{\"status\":\"ACCEPTED\"}")
                .andExpect(status().isOk());
        assertEquals(2, titles(driver).size());
        send(admin, delete("/api/v1/drivers/" + driverId)).andExpect(status().isConflict());

        long invoiceId = body(send(admin, post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100}"""
                .formatted(shipmentId, LocalDate.now()))
                .andExpect(status().isCreated())).get("id").asLong();
        assertNotNull(jdbcTemplate.queryForObject(
                "select pdf_storage_name from invoices where id = ?", String.class, invoiceId));
        byte[] pdf = send(admin, get("/api/v1/invoices/" + invoiceId + "/pdf"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

        send(admin, patch(shipment + "/status"), "{\"status\":\"CANCELLED\"}")
                .andExpect(status().isOk());
        assertEquals(3, titles(driver).size());
        send(admin, patch(shipment + "/customer-contact"), "{\"customerPhone\":\"+919800022222\"}")
                .andExpect(status().isBadRequest());
        send(admin, post(shipment + "/customer-invitation"))
                .andExpect(status().isBadRequest());
    }

    private List<String> titles(String token) throws Exception {
        return body(send(token, get("/api/v1/notifications"))).findValuesAsText("title");
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request, String content)
            throws Exception {
        return send(token, request.contentType("application/json").content(content));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
