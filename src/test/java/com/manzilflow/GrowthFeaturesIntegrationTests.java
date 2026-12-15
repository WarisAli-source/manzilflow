package com.manzilflow;

import java.time.LocalDate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("local")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:growth;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"})
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class GrowthFeaturesIntegrationTests {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LoginSecurityService loginSecurityService;

    @Test
    void planLimitsExpiriesCostsClaimsAndCsv() throws Exception {
        String admin = body(send(null, post("/api/v1/auth/register"), """
                {"companyName":"Eta","companyEmail":"office@eta.test","companyPhone":"+123456781",
                 "address":"Main Road","firstName":"Eli","lastName":"Admin",
                 "email":"admin@eta.test","password":"password123"}""")
                .andExpect(status().isCreated())).get("accessToken").asText();
        long companyId = body(send(admin, get("/api/v1/company"))).get("id").asLong();
        String owner = jwtService.generateToken("platform:+919800000000");

        send(owner, put("/api/v1/platform/companies/" + companyId + "/plan"),
                "{\"planName\":\"Starter\",\"maxDrivers\":1,\"maxShipmentsPerMonth\":1,\"monthlyPrice\":999}")
                .andExpect(status().isOk());
        send(owner, get("/api/v1/platform/companies/overview"))
                .andExpect(jsonPath("$.companies").value(1))
                .andExpect(jsonPath("$.monthlyRecurring").value(999))
                .andExpect(jsonPath("$.items[0].dormant").value(true));

        String soon = LocalDate.now().plusDays(10).toString();
        String driver = """
                {"driverCode":"%s","firstName":"Ed","lastName":"Driver","phoneNumber":"%s",
                 "licenseNumber":"L1","licenseExpiryDate":"%s"}""";
        send(admin, post("/api/v1/drivers"), driver.formatted("D1", "+14155550111", soon))
                .andExpect(status().isCreated());
        send(admin, post("/api/v1/drivers"), driver.formatted("D2", "+14155550112", soon))
                .andExpect(status().isConflict());
        send(admin, get("/api/v1/expiries")).andExpect(jsonPath("$[0].kind").value("DRIVER"));

        long vehicleId = body(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"V9","vehicleType":"Van","capacity":500,"registrationNumber":"R9",
                 "insuranceExpiryDate":"%s"}""".formatted(LocalDate.now().plusYears(1)))
                .andExpect(status().isCreated())).get("id").asLong();
        send(admin, post("/api/v1/expenses"), "{\"vehicleId\":%d,\"type\":\"FUEL\",\"amount\":250,\"date\":\"%s\"}"
                .formatted(vehicleId, LocalDate.now())).andExpect(status().isOk());
        send(admin, get("/api/v1/fleet/profit")).andExpect(jsonPath("$[0].expenses").value(250));

        long shipmentId = body(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Cy","customerPhone":"+919800033333","pickupAddress":"A",
                 "deliveryAddress":"B","weight":2}""").andExpect(status().isCreated()))
                .get("id").asLong();
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Cy","customerPhone":"+919800033333","pickupAddress":"A",
                 "deliveryAddress":"B","weight":2}""").andExpect(status().isConflict());
        send(admin, post("/api/v1/contacts"), "{\"name\":\"Cy\",\"phone\":\"+919800033333\",\"creditLimit\":10}")
                .andExpect(status().isOk());
        send(admin, post("/api/v1/invoices"), "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                .formatted(shipmentId, LocalDate.now())).andExpect(status().isCreated());
        send(admin, get("/api/v1/statements")).andExpect(jsonPath("$[0].overLimit").value(true));

        long claimId = body(send(admin, post("/api/v1/claims"),
                "{\"shipmentId\":%d,\"type\":\"DAMAGE\",\"description\":\"Dented\",\"claimedAmount\":50}"
                        .formatted(shipmentId)).andExpect(status().isOk())).get("id").asLong();
        send(admin, patch("/api/v1/claims/" + claimId), "{\"status\":\"REFUNDED\"}")
                .andExpect(status().isBadRequest());
        send(admin, patch("/api/v1/claims/" + claimId), "{\"status\":\"APPROVED\",\"approvedAmount\":40}")
                .andExpect(status().isOk());

        send(admin, put("/api/v1/company/branding"), "{\"brandColor\":\"#aa3300\"}")
                .andExpect(jsonPath("$.brandColor").value("#aa3300"));
        send(admin, put("/api/v1/company/branding"), "{\"brandColor\":\"red\"}")
                .andExpect(status().isBadRequest());

        send(owner, post("/api/v1/platform/companies/" + companyId + "/payments"),
                "{\"amount\":999,\"months\":2,\"method\":\"UPI\"}").andExpect(status().isOk());
        send(owner, post("/api/v1/platform/announcements"),
                "{\"message\":\"Maintenance tonight\",\"severity\":\"WARNING\",\"days\":2}")
                .andExpect(status().isOk());
        send(admin, get("/api/v1/announcements/active")).andExpect(jsonPath("$.length()").value(1));
        send(owner, get("/api/v1/platform/analytics")).andExpect(jsonPath("$.shipments").value(1))
                .andExpect(jsonPath("$.daily.length()").value(30));
        send(owner, get("/api/v1/platform/audit")).andExpect(jsonPath("$[0].action").exists());

        MockMultipartFile csv = new MockMultipartFile("file", "d.csv", "text/csv",
                ("code,first,last,phone,licence,expiry\nX1,A,B,+14155550199,L9," + soon + "\n").getBytes());
        // The plan allows one driver, so the import row is refused and reported.
        String result = mockMvc.perform(multipart("/api/v1/import/drivers").file(csv).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(result.contains("\"imported\":0"));
        String export = send(admin, get("/api/v1/export/drivers")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(2, export.trim().split("\n").length);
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
