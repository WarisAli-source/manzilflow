package com.manzilflow;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.manzilflow.shipment.service.ShipmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/** Needs a real server: MockMvc does not perform the container's error dispatch. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:errors;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"})
class ServerErrorIntegrationTests {

    @Value("${local.server.port}")
    private int port;

    @MockitoBean
    private ShipmentService shipmentService;

    @Test
    void serverErrorIsNotReportedAsSignedOut() throws Exception {
        when(shipmentService.track("BOOM", null)).thenThrow(new IllegalStateException("boom"));

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(
                        "http://localhost:" + port + "/api/v1/tracking/BOOM")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(500, response.statusCode());
    }
}
