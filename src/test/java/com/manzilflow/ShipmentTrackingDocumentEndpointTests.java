package com.manzilflow;

import com.manzilflow.support.DefaultApiTests;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShipmentTrackingDocumentEndpointTests extends DefaultApiTests {

    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    private static final long MISSING_ID = 999_999_999L;

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void shipmentCreateListAndGetAreTenantScoped() throws Exception {
        String admin = register("Sd List A", "sdlista", "+14155553001");
        String otherAdmin = register("Sd List B", "sdlistb", "+14155553002");

        JsonNode shipment = createShipment(admin, "+14155553003");
        long shipmentId = shipment.get("id").asLong();
        assertEquals("CREATED", shipment.get("status").asText());
        assertEquals("Jane Receiver", shipment.get("customerName").asText());
        assertTrue(shipment.get("assignedDriverId").isNull());
        assertTrue(shipment.get("shipmentNumber").asText().startsWith("SHP-"));

        send(admin, get("/api/v1/shipments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].status").value("CREATED"));
        send(admin, get("/api/v1/shipments").param("status", "CREATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        send(admin, get("/api/v1/shipments").param("status", "DELIVERED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
        send(admin, get("/api/v1/shipments").param("driverId", String.valueOf(MISSING_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
        send(otherAdmin, get("/api/v1/shipments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        // Invalid paging, sorting and date-range parameters are rejected, not ignored.
        send(admin, get("/api/v1/shipments").param("size", "0"))
                .andExpect(status().isBadRequest());
        send(admin, get("/api/v1/shipments").param("page", "-1"))
                .andExpect(status().isBadRequest());
        send(admin, get("/api/v1/shipments").param("sortBy", "customerName"))
                .andExpect(status().isBadRequest());
        send(admin, get("/api/v1/shipments").param("direction", "sideways"))
                .andExpect(status().isBadRequest());
        send(admin, get("/api/v1/shipments")
                        .param("fromDate", "2030-01-02").param("toDate", "2030-01-01"))
                .andExpect(status().isBadRequest());
        send(admin, get("/api/v1/shipments").param("status", "BOGUS"))
                .andExpect(status().isBadRequest());

        send(admin, get("/api/v1/shipments/" + shipmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerPhone").value("+14155553003"))
                .andExpect(jsonPath("$.timeline.length()").value(1))
                .andExpect(jsonPath("$.timeline[0].newStatus").value("CREATED"));
        send(otherAdmin, get("/api/v1/shipments/" + shipmentId))
                .andExpect(status().isNotFound());
        send(admin, get("/api/v1/shipments/" + MISSING_ID))
                .andExpect(status().isNotFound());
        send(null, get("/api/v1/shipments")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/shipments/" + shipmentId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shipmentCreateValidationAndRoleChecks() throws Exception {
        String admin = register("Sd Valid", "sdvalid", "+14155553011");
        String dispatcher = createUser(admin, "dispatcher@sdvalid.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDVALID-D1", "+14155553012");
        String driver = createDriverUser(admin, "driver@sdvalid.test", driverId);
        String valid = """
                {"customerName":"Jane Receiver","customerPhone":"+14155553013",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""";

        send(dispatcher, post("/api/v1/shipments"), valid)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"));
        send(driver, post("/api/v1/shipments"), valid).andExpect(status().isForbidden());
        send(null, post("/api/v1/shipments"), valid).andExpect(status().isUnauthorized());

        send(admin, post("/api/v1/shipments"), """
                {"customerName":" ","customerPhone":"+14155553014",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""").andExpect(status().isBadRequest());
        // Receiver phone must be E.164, including the leading plus.
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"4155553014",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""").andExpect(status().isBadRequest());
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"+14155553014",
                 "customerEmail":"not-an-email","pickupAddress":"10 Pickup Road",
                 "deliveryAddress":"25 Delivery Avenue","weight":10}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"+14155553014",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":0}""").andExpect(status().isBadRequest());
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"+14155553014",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue"}""")
                .andExpect(status().isBadRequest());
        send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"+14155553014",
                 "pickupAddress":" ","deliveryAddress":"25 Delivery Avenue","weight":10}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void assignmentHistoryAndReassignment() throws Exception {
        String admin = register("Sd Assign", "sdassign", "+14155553021");
        String otherAdmin = register("Sd Assign B", "sdassignb", "+14155553022");
        long driverOneId = createDriver(admin, "SDASSIGN-D1", "+14155553023");
        long driverTwoId = createDriver(admin, "SDASSIGN-D2", "+14155553024");
        long vehicleOneId = createVehicle(admin, "SDASSIGN-V1");
        long vehicleTwoId = createVehicle(admin, "SDASSIGN-V2");
        String driverOne = createDriverUser(admin, "driver@sdassign.test", driverOneId);
        String driverTwo = createDriverUser(admin, "driver2@sdassign.test", driverTwoId);
        long shipmentId = createShipment(admin, "+14155553025").get("id").asLong();
        String shipment = "/api/v1/shipments/" + shipmentId;

        JsonNode assigned = body(assign(admin, shipmentId, driverOneId, vehicleOneId));
        assertEquals("ASSIGNED", assigned.get("status").asText());
        assertEquals(driverOneId, assigned.get("assignedDriverId").asLong());
        assertEquals(vehicleOneId, assigned.get("assignedVehicleId").asLong());

        JsonNode history = body(send(admin, get(shipment + "/assignment-history"))
                .andExpect(status().isOk()));
        assertEquals(1, history.size());
        assertTrue(history.get(0).get("previousDriverId").isNull());
        assertEquals(driverOneId, history.get(0).get("newDriverId").asLong());
        assertEquals(vehicleOneId, history.get(0).get("newVehicleId").asLong());

        assign(admin, shipmentId, driverTwoId, vehicleTwoId);
        history = body(send(admin, get(shipment + "/assignment-history"))
                .andExpect(status().isOk()));
        assertEquals(2, history.size());
        // Newest change first.
        assertEquals(driverOneId, history.get(0).get("previousDriverId").asLong());
        assertEquals(driverTwoId, history.get(0).get("newDriverId").asLong());
        assertEquals(vehicleOneId, history.get(0).get("previousVehicleId").asLong());
        assertEquals(vehicleTwoId, history.get(0).get("newVehicleId").asLong());

        // Only the currently assigned driver can see the shipment and its history.
        send(driverTwo, get(shipment)).andExpect(status().isOk());
        send(driverTwo, get(shipment + "/assignment-history")).andExpect(status().isOk());
        send(driverOne, get(shipment)).andExpect(status().isForbidden());
        send(driverOne, get(shipment + "/assignment-history"))
                .andExpect(status().isForbidden());
        send(driverTwo, get("/api/v1/shipments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        send(driverOne, get("/api/v1/shipments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
        send(driverTwo, get("/api/v1/shipments")
                        .param("driverId", String.valueOf(driverOneId)))
                .andExpect(status().isForbidden());
        send(otherAdmin, get(shipment + "/assignment-history"))
                .andExpect(status().isNotFound());
        send(null, get(shipment + "/assignment-history"))
                .andExpect(status().isUnauthorized());
    }

@Test
    void reassignmentAfterAcceptanceAndPickupResetsToAssigned() throws Exception {
        String admin = register("Sd Reassign", "sdreassign", "+14155553201");
        long driverOneId = createDriver(admin, "SDREASSIGN-D1", "+14155553202");
        long driverTwoId = createDriver(admin, "SDREASSIGN-D2", "+14155553203");
        long driverThreeId = createDriver(admin, "SDREASSIGN-D3", "+14155553204");
        long vehicleId = createVehicle(admin, "SDREASSIGN-V1");
        String driverOne = createDriverUser(admin, "driver@sdreassign.test", driverOneId);
        String driverTwo = createDriverUser(admin, "driver2@sdreassign.test", driverTwoId);
        String driverThree = createDriverUser(admin, "driver3@sdreassign.test", driverThreeId);
        long shipmentId = createShipment(admin, "+14155553205").get("id").asLong();
        String shipment = "/api/v1/shipments/" + shipmentId;

        assign(admin, shipmentId, driverOneId, vehicleId);
        move(driverOne, shipmentId, "ACCEPTED").andExpect(status().isOk());

        // Reassigning after acceptance works and sends the shipment back to
        // ASSIGNED so the new driver accepts it themselves.
        JsonNode reassigned = body(assign(admin, shipmentId, driverTwoId, vehicleId));
        assertEquals("ASSIGNED", reassigned.get("status").asText());
        assertEquals(driverTwoId, reassigned.get("assignedDriverId").asLong());
        send(driverOne, get(shipment)).andExpect(status().isForbidden());
        assertTrue(hasNotification(driverOne, "Shipment reassigned", shipmentId));
        assertTrue(hasNotification(driverTwo, "New shipment assigned to you", shipmentId));

        move(driverTwo, shipmentId, "ACCEPTED").andExpect(status().isOk());
        move(driverTwo, shipmentId, "PICKED_UP").andExpect(status().isOk());

        // Reassigning after pickup also works: back to ASSIGNED, so the new
        // driver confirms possession by accepting and marking pickup again.
        reassigned = body(assign(admin, shipmentId, driverThreeId, vehicleId));
        assertEquals("ASSIGNED", reassigned.get("status").asText());
        assertEquals(driverThreeId, reassigned.get("assignedDriverId").asLong());
        JsonNode timeline = reassigned.get("timeline");
        JsonNode lastStep = timeline.get(timeline.size() - 1);
        assertEquals("PICKED_UP", lastStep.get("oldStatus").asText());
        assertEquals("ASSIGNED", lastStep.get("newStatus").asText());
        send(driverTwo, get(shipment)).andExpect(status().isForbidden());
        send(driverThree, get(shipment)).andExpect(status().isOk());
        assertTrue(hasNotification(driverTwo, "Shipment reassigned", shipmentId));
        assertTrue(notificationMessage(driverThree, "New shipment assigned to you", shipmentId)
                .contains("already picked up"));

        JsonNode history = body(send(admin, get(shipment + "/assignment-history"))
                .andExpect(status().isOk()));
        assertEquals(3, history.size());
        assertEquals(driverTwoId, history.get(0).get("previousDriverId").asLong());
        assertEquals(driverThreeId, history.get(0).get("newDriverId").asLong());
        assertEquals(driverOneId, history.get(1).get("previousDriverId").asLong());
        assertEquals(driverTwoId, history.get(1).get("newDriverId").asLong());

        // A no-change reassignment is a conflict, not a silent reset.
        send(admin, post(shipment + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverThreeId, vehicleId))
                .andExpect(status().isConflict());
    }

    @Test
    void reassignmentInTransitAndOutForDeliveryButNotAfterDelivery() throws Exception {
        String admin = register("Sd Reassign B", "sdreassignb", "+14155553211");
        long driverOneId = createDriver(admin, "SDREASSIGNB-D1", "+14155553212");
        long driverTwoId = createDriver(admin, "SDREASSIGNB-D2", "+14155553213");
        long vehicleId = createVehicle(admin, "SDREASSIGNB-V1");
        String driverOne = createDriverUser(admin, "driver@sdreassignb.test", driverOneId);
        long shipmentId = createShipment(admin, "+14155553214").get("id").asLong();

        assign(admin, shipmentId, driverOneId, vehicleId);
        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT"}) {
            move(driverOne, shipmentId, next).andExpect(status().isOk());
        }
        JsonNode reassigned = body(assign(admin, shipmentId, driverTwoId, vehicleId));
        assertEquals("ASSIGNED", reassigned.get("status").asText());

        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT",
                "OUT_FOR_DELIVERY"}) {
            move(admin, shipmentId, next).andExpect(status().isOk());
        }
        reassigned = body(assign(admin, shipmentId, driverOneId, vehicleId));
        assertEquals("ASSIGNED", reassigned.get("status").asText());
        assertEquals(driverOneId, reassigned.get("assignedDriverId").asLong());

        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT",
                "OUT_FOR_DELIVERY"}) {
            move(driverOne, shipmentId, next).andExpect(status().isOk());
        }
        upload(driverOne, shipmentId, "DELIVERY_PROOF").andExpect(status().isCreated());
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver has no account\"}").andExpect(status().isOk());
        // DELIVERED is terminal for assignment too.
        send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverTwoId, vehicleId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Delivered or cancelled shipments cannot be assigned"));
    }

    @Test
    void assignmentRejectsMissingForeignAndBusyResources() throws Exception {
        String admin = register("Sd Busy", "sdbusy", "+14155553031");
        String otherAdmin = register("Sd Busy B", "sdbusyb", "+14155553032");
        long driverId = createDriver(admin, "SDBUSY-D1", "+14155553033");
        long secondDriverId = createDriver(admin, "SDBUSY-D2", "+14155553034");
        long vehicleId = createVehicle(admin, "SDBUSY-V1");
        long secondVehicleId = createVehicle(admin, "SDBUSY-V2");
        long foreignDriverId = createDriver(otherAdmin, "SDBUSYB-D1", "+14155553035");
        long foreignVehicleId = createVehicle(otherAdmin, "SDBUSYB-V1");
        String driver = createDriverUser(admin, "driver@sdbusy.test", driverId);
        long shipmentId = createShipment(admin, "+14155553036").get("id").asLong();
        long secondShipmentId = createShipment(admin, "+14155553037").get("id").asLong();
        String assignment = "/api/v1/shipments/" + shipmentId + "/assignment";

        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(MISSING_ID, vehicleId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Driver not found"));
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, MISSING_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Vehicle not found"));
        // Another company's driver and vehicle look exactly like missing ones.
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(foreignDriverId, vehicleId))
                .andExpect(status().isNotFound());
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, foreignVehicleId))
                .andExpect(status().isNotFound());
        send(admin, post(assignment), "{}").andExpect(status().isBadRequest());
        send(driver, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isForbidden());
        send(null, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isUnauthorized());
        send(otherAdmin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(foreignDriverId, foreignVehicleId))
                .andExpect(status().isNotFound());

        // Expired licence or insurance also blocks assignment.
        long expiredDriverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"SDBUSY-D3","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"+14155553038","licenseNumber":"LIC-SDBUSY-D3",
                 "licenseExpiryDate":"%s"}""".formatted(LocalDate.now().minusDays(1))));
        long expiredVehicleId = id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"SDBUSY-V3","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"REG-SDBUSY-V3","insuranceExpiryDate":"%s"}"""
                .formatted(LocalDate.now().minusDays(1))));
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(expiredDriverId, vehicleId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Cannot assign a driver with an expired license"));
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, expiredVehicleId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Cannot assign a vehicle with expired insurance"));

        assign(admin, shipmentId, driverId, vehicleId);
        String secondAssignment = "/api/v1/shipments/" + secondShipmentId + "/assignment";
        send(admin, post(secondAssignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, secondVehicleId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Driver already has an active shipment"));
        send(admin, post(secondAssignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(secondDriverId, vehicleId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Vehicle already has an active shipment"));

        // Cancelling the first shipment frees both the driver and the vehicle.
        move(admin, shipmentId, "CANCELLED").andExpect(status().isOk());
        assign(admin, secondShipmentId, driverId, vehicleId);
        // A cancelled shipment can no longer be assigned at all.
        send(admin, post(assignment),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(secondDriverId, secondVehicleId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Delivered or cancelled shipments cannot be assigned"));
    }

    @Test
    void statusTransitionsEnforceOrderAndRoles() throws Exception {
        String admin = register("Sd Status", "sdstatus", "+14155553041");
        String otherAdmin = register("Sd Status B", "sdstatusb", "+14155553042");
        String dispatcher = createUser(admin, "dispatcher@sdstatus.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDSTATUS-D1", "+14155553043");
        long otherDriverId = createDriver(admin, "SDSTATUS-D2", "+14155553044");
        long vehicleId = createVehicle(admin, "SDSTATUS-V1");
        String driver = createDriverUser(admin, "driver@sdstatus.test", driverId);
        String otherDriver = createDriverUser(admin, "driver2@sdstatus.test", otherDriverId);
        long shipmentId = createShipment(admin, "+14155553045").get("id").asLong();

        // CREATED can only be cancelled; assignment is a separate endpoint.
        move(admin, shipmentId, "ACCEPTED").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Invalid shipment status transition from CREATED to ACCEPTED"));
        move(admin, shipmentId, "ASSIGNED").andExpect(status().isBadRequest());
        move(admin, shipmentId, "DELIVERED").andExpect(status().isBadRequest());

        assign(admin, shipmentId, driverId, vehicleId);
        move(driver, shipmentId, "PICKED_UP").andExpect(status().isBadRequest());
        move(driver, shipmentId, "CANCELLED").andExpect(status().isForbidden());
        move(otherDriver, shipmentId, "ACCEPTED").andExpect(status().isForbidden());
        move(otherAdmin, shipmentId, "CANCELLED").andExpect(status().isNotFound());
        send(null, patch("/api/v1/shipments/" + shipmentId + "/status"),
                "{\"status\":\"ACCEPTED\"}").andExpect(status().isUnauthorized());
        send(admin, patch("/api/v1/shipments/" + shipmentId + "/status"),
                "{\"status\":\"BOGUS\"}").andExpect(status().isBadRequest());
        send(admin, patch("/api/v1/shipments/" + shipmentId + "/status"), "{}")
                .andExpect(status().isBadRequest());
        send(admin, patch("/api/v1/shipments/" + MISSING_ID + "/status"),
                "{\"status\":\"CANCELLED\"}").andExpect(status().isNotFound());

        move(dispatcher, shipmentId, "ACCEPTED").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        move(driver, shipmentId, "PICKED_UP").andExpect(status().isOk());
        move(driver, shipmentId, "IN_TRANSIT").andExpect(status().isOk());
        move(driver, shipmentId, "DELIVERED").andExpect(status().isBadRequest());
        move(driver, shipmentId, "OUT_FOR_DELIVERY").andExpect(status().isOk());
        move(driver, shipmentId, "IN_TRANSIT").andExpect(status().isBadRequest());

        move(admin, shipmentId, "CANCELLED").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        // CANCELLED is terminal.
        move(admin, shipmentId, "ACCEPTED").andExpect(status().isBadRequest());
        move(admin, shipmentId, "CANCELLED").andExpect(status().isBadRequest());
    }

    @Test
    void customerContactUpdateRules() throws Exception {
        String admin = register("Sd Contact", "sdcontact", "+14155553051");
        String otherAdmin = register("Sd Contact B", "sdcontactb", "+14155553052");
        String dispatcher = createUser(admin, "dispatcher@sdcontact.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDCONTACT-D1", "+14155553053");
        String driver = createDriverUser(admin, "driver@sdcontact.test", driverId);
        long shipmentId = createShipment(admin, "+14155553054").get("id").asLong();
        String contact = "/api/v1/shipments/" + shipmentId + "/customer-contact";

        send(dispatcher, patch(contact), "{\"customerPhone\":\"+14155553055\"}")
                .andExpect(status().isNoContent());
        send(admin, get("/api/v1/shipments/" + shipmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerPhone").value("+14155553055"));
        // Repeating the same number is a harmless no-op.
        send(admin, patch(contact), "{\"customerPhone\":\"+14155553055\"}")
                .andExpect(status().isNoContent());

        send(admin, patch(contact), "{\"customerPhone\":\"12345\"}")
                .andExpect(status().isBadRequest());
        send(admin, patch(contact), "{\"customerPhone\":\" \"}")
                .andExpect(status().isBadRequest());
        send(driver, patch(contact), "{\"customerPhone\":\"+14155553056\"}")
                .andExpect(status().isForbidden());
        send(null, patch(contact), "{\"customerPhone\":\"+14155553056\"}")
                .andExpect(status().isUnauthorized());
        send(otherAdmin, patch(contact), "{\"customerPhone\":\"+14155553056\"}")
                .andExpect(status().isNotFound());
        send(admin, patch("/api/v1/shipments/" + MISSING_ID + "/customer-contact"),
                "{\"customerPhone\":\"+14155553056\"}").andExpect(status().isNotFound());

        move(admin, shipmentId, "CANCELLED").andExpect(status().isOk());
        send(admin, patch(contact), "{\"customerPhone\":\"+14155553056\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Receiver details are locked for a cancelled shipment"));
    }

    @Test
    void customerInvitationIssueAndLogs() throws Exception {
        String admin = register("Sd Invite", "sdinvite", "+14155553061");
        String otherAdmin = register("Sd Invite B", "sdinviteb", "+14155553062");
        String dispatcher = createUser(admin, "dispatcher@sdinvite.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDINVITE-D1", "+14155553063");
        String driver = createDriverUser(admin, "driver@sdinvite.test", driverId);
        long shipmentId = createShipment(admin, "+14155553064").get("id").asLong();
        String invitation = "/api/v1/shipments/" + shipmentId + "/customer-invitation";
        String logs = invitation + "/logs";

        send(admin, get(logs)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(dispatcher, post(invitation)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkedAutomatically").value(false))
                .andExpect(jsonPath("$.expiresAt").exists());
        send(admin, get(logs)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].eventType").value("ISSUED"));

        // Issuing again supersedes the pending invitation.
        send(admin, post(invitation)).andExpect(status().isCreated());
        send(admin, get(logs)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].eventType").value("ISSUED"));

        send(driver, post(invitation)).andExpect(status().isForbidden());
        send(driver, get(logs)).andExpect(status().isForbidden());
        send(null, post(invitation)).andExpect(status().isUnauthorized());
        send(null, get(logs)).andExpect(status().isUnauthorized());
        send(otherAdmin, post(invitation)).andExpect(status().isNotFound());
        send(otherAdmin, get(logs)).andExpect(status().isNotFound());
        send(admin, post("/api/v1/shipments/" + MISSING_ID + "/customer-invitation"))
                .andExpect(status().isNotFound());
        send(admin, get("/api/v1/shipments/" + MISSING_ID + "/customer-invitation/logs"))
                .andExpect(status().isNotFound());

        long cancelledId = createShipment(admin, "+14155553065").get("id").asLong();
        move(admin, cancelledId, "CANCELLED").andExpect(status().isOk());
        send(admin, post("/api/v1/shipments/" + cancelledId + "/customer-invitation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Receiver details are locked for a cancelled shipment"));
        send(admin, get("/api/v1/shipments/" + cancelledId + "/customer-invitation/logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void deliveryExceptionRequiresAdminProofAndOutForDelivery() throws Exception {
        String admin = register("Sd Except", "sdexcept", "+14155553071");
        String otherAdmin = register("Sd Except B", "sdexceptb", "+14155553072");
        String dispatcher = createUser(admin, "dispatcher@sdexcept.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDEXCEPT-D1", "+14155553073");
        long vehicleId = createVehicle(admin, "SDEXCEPT-V1");
        String driver = createDriverUser(admin, "driver@sdexcept.test", driverId);
        long shipmentId = createShipment(admin, "+14155553074").get("id").asLong();
        String exceptions = "/api/v1/shipments/" + shipmentId + "/delivery-exceptions";
        String reason = "{\"reason\":\"Receiver has no account\"}";

        // Not out for delivery yet, so even the admin cannot use the exception.
        send(admin, post(exceptions), reason).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Delivery exceptions are only available for out-for-delivery shipments"));

        assign(admin, shipmentId, driverId, vehicleId);
        driveToOutForDelivery(driver, shipmentId);

        send(dispatcher, post(exceptions), reason).andExpect(status().isForbidden());
        send(driver, post(exceptions), reason).andExpect(status().isForbidden());
        send(null, post(exceptions), reason).andExpect(status().isUnauthorized());
        send(otherAdmin, post(exceptions), reason).andExpect(status().isNotFound());
        send(admin, post("/api/v1/shipments/" + MISSING_ID + "/delivery-exceptions"), reason)
                .andExpect(status().isNotFound());
        send(admin, post(exceptions), "{\"reason\":\" \"}")
                .andExpect(status().isBadRequest());
        // Delivery proof is still required; only the signature and code are bypassed.
        send(admin, post(exceptions), reason).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("At least one delivery proof document is required"));

        upload(driver, shipmentId, "DELIVERY_PROOF").andExpect(status().isCreated());
        send(admin, post(exceptions), reason).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
        send(admin, post(exceptions), reason).andExpect(status().isBadRequest());
    }

    @Test
    void publicTrackingHidesLocationsAndUnknownNumberIs404() throws Exception {
        String admin = register("Sd Track", "sdtrack", "+14155553081");
        long driverId = createDriver(admin, "SDTRACK-D1", "+14155553082");
        long vehicleId = createVehicle(admin, "SDTRACK-V1");
        String driver = createDriverUser(admin, "driver@sdtrack.test", driverId);
        JsonNode shipment = createShipment(admin, "+14155553083");
        long shipmentId = shipment.get("id").asLong();
        String number = shipment.get("shipmentNumber").asText();
        String token = shipment.get("publicTrackingToken").asText();
        assertTrue(token.length() >= 32);
        assign(admin, shipmentId, driverId, vehicleId);
        move(driver, shipmentId, "ACCEPTED").andExpect(status().isOk());
        send(driver, post("/api/v1/tracking/locations"),
                "{\"shipmentId\":%d,\"latitude\":19.07,\"longitude\":72.87}"
                        .formatted(shipmentId))
                .andExpect(status().isOk());

        // The sequential number alone is not enough: no token and a wrong
        // token both 404, so shipments cannot be enumerated publicly.
        mockMvc.perform(get("/api/v1/tracking/" + number))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/tracking/" + number).param("token", "guessed"))
                .andExpect(status().isNotFound());
        // With the unguessable token, anyone can read the status, but never
        // where the driver is or who receives it.
        mockMvc.perform(get("/api/v1/tracking/" + number).param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipmentNumber").value(number))
                .andExpect(jsonPath("$.currentStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.pickupLocation").isEmpty())
                .andExpect(jsonPath("$.deliveryLocation").isEmpty())
                .andExpect(jsonPath("$.latestLocation").isEmpty())
                .andExpect(jsonPath("$.locationHistory").isEmpty())
                .andExpect(jsonPath("$.customerPhone").doesNotExist())
                .andExpect(jsonPath("$.customerName").doesNotExist())
                .andExpect(jsonPath("$.timeline.length()").value(3))
                .andExpect(jsonPath("$.timeline[2].status").value("ACCEPTED"));
        // Signing in does not change the public view either.
        send(admin, get("/api/v1/tracking/" + number).param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickupLocation").isEmpty())
                .andExpect(jsonPath("$.deliveryLocation").isEmpty())
                .andExpect(jsonPath("$.latestLocation").isEmpty())
                .andExpect(jsonPath("$.locationHistory").isEmpty());
        mockMvc.perform(get("/api/v1/tracking/SHP-0000-UNKNOWN")
                        .param("token", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void trackingLocationsAccessAndValidation() throws Exception {
        String admin = register("Sd Loc", "sdloc", "+14155553091");
        String otherAdmin = register("Sd Loc B", "sdlocb", "+14155553092");
        String dispatcher = createUser(admin, "dispatcher@sdloc.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDLOC-D1", "+14155553093");
        long otherDriverId = createDriver(admin, "SDLOC-D2", "+14155553094");
        long vehicleId = createVehicle(admin, "SDLOC-V1");
        String driver = createDriverUser(admin, "driver@sdloc.test", driverId);
        String otherDriver = createDriverUser(admin, "driver2@sdloc.test", otherDriverId);
        JsonNode shipment = createShipment(admin, "+14155553095");
        long shipmentId = shipment.get("id").asLong();
        String number = shipment.get("shipmentNumber").asText();
        long foreignShipmentId = createShipment(otherAdmin, "+14155553096").get("id").asLong();
        assign(admin, shipmentId, driverId, vehicleId);
        String locations = "/api/v1/tracking/locations";
        String valid = "{\"shipmentId\":%d,\"latitude\":19.07,\"longitude\":72.87}"
                .formatted(shipmentId);

        // Only the assigned driver may report a position.
        send(admin, post(locations), valid).andExpect(status().isForbidden());
        send(dispatcher, post(locations), valid).andExpect(status().isForbidden());
        send(null, post(locations), valid).andExpect(status().isUnauthorized());
        send(otherDriver, post(locations), valid).andExpect(status().isForbidden());
        send(driver, post(locations),
                "{\"shipmentId\":%d,\"latitude\":19.07,\"longitude\":72.87}"
                        .formatted(MISSING_ID))
                .andExpect(status().isNotFound());
        send(driver, post(locations),
                "{\"shipmentId\":%d,\"latitude\":19.07,\"longitude\":72.87}"
                        .formatted(foreignShipmentId))
                .andExpect(status().isNotFound());
        send(driver, post(locations),
                "{\"shipmentId\":%d,\"latitude\":91,\"longitude\":72.87}".formatted(shipmentId))
                .andExpect(status().isBadRequest());
        send(driver, post(locations),
                "{\"shipmentId\":%d,\"latitude\":19.07,\"longitude\":-181}"
                        .formatted(shipmentId))
                .andExpect(status().isBadRequest());
        send(driver, post(locations), "{\"latitude\":19.07,\"longitude\":72.87}")
                .andExpect(status().isBadRequest());
        send(driver, post(locations), """
                {"shipmentId":%d,"latitude":19.07,"longitude":72.87,
                 "estimatedArrivalAt":"2020-01-01T00:00:00Z"}""".formatted(shipmentId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Estimated arrival must be in the future"));

        JsonNode recorded = body(send(driver, post(locations), """
                {"shipmentId":%d,"latitude":19.07,"longitude":72.87,
                 "accuracyMeters":12.5}""".formatted(shipmentId))
                .andExpect(status().isOk()));
        assertEquals(19.07, recorded.get("latitude").asDouble(), 0.001);
        assertEquals(72.87, recorded.get("longitude").asDouble(), 0.001);
        assertTrue(recorded.hasNonNull("recordedAt"));

        String history = "/api/v1/tracking/" + number + "/locations";
        send(admin, get(history)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        send(dispatcher, get(history)).andExpect(status().isOk());
        send(driver, get(history)).andExpect(status().isOk());
        send(otherDriver, get(history)).andExpect(status().isForbidden());
        send(otherAdmin, get(history)).andExpect(status().isNotFound());
        send(null, get(history)).andExpect(status().isUnauthorized());
        send(admin, get("/api/v1/tracking/SHP-0000-UNKNOWN/locations"))
                .andExpect(status().isNotFound());

        // Once cancelled, the shipment is no longer actively assigned.
        move(admin, shipmentId, "CANCELLED").andExpect(status().isOk());
        send(driver, post(locations), valid).andExpect(status().isForbidden());
    }

    @Test
    void inboundReceiptsAdminOnlyAndTenantScoped() throws Exception {
        String admin = register("Sd Inbound", "sdinbound", "+14155553101");
        String otherAdmin = register("Sd Inbound B", "sdinboundb", "+14155553102");
        String dispatcher = createUser(admin, "dispatcher@sdinbound.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDINBOUND-D1", "+14155553103");
        String driver = createDriverUser(admin, "driver@sdinbound.test", driverId);
        String receipts = "/api/v1/inbound-receipts";

        send(admin, post(receipts), """
                {"senderName":"Acme Supplies","senderPhone":"+14155553104",
                 "trackingNumber":"EXT-SDINBOUND-1","description":"Two cartons of parts",
                 "itemCondition":"GOOD","notes":"Left at gate"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderName").value("Acme Supplies"))
                .andExpect(jsonPath("$.trackingNumber").value("EXT-SDINBOUND-1"))
                .andExpect(jsonPath("$.itemCondition").value("GOOD"))
                .andExpect(jsonPath("$.receivedByUserId").exists())
                .andExpect(jsonPath("$.receivedAt").exists());
        // Only sender, description and condition are required.
        send(admin, post(receipts), """
                {"senderName":"Broken Goods Ltd","description":"Cracked casing",
                 "itemCondition":"DAMAGED"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderPhone").isEmpty())
                .andExpect(jsonPath("$.trackingNumber").isEmpty());

        JsonNode list = body(send(admin, get(receipts)).andExpect(status().isOk()));
        assertEquals(2, list.size());
        List<String> senders = list.findValuesAsText("senderName");
        assertTrue(senders.contains("Acme Supplies"));
        assertTrue(senders.contains("Broken Goods Ltd"));
        // Another company sees none of these receipts.
        send(otherAdmin, get(receipts)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String valid = """
                {"senderName":"Acme Supplies","description":"One carton",
                 "itemCondition":"GOOD"}""";
        send(dispatcher, get(receipts)).andExpect(status().isForbidden());
        send(dispatcher, post(receipts), valid).andExpect(status().isForbidden());
        send(driver, get(receipts)).andExpect(status().isForbidden());
        send(driver, post(receipts), valid).andExpect(status().isForbidden());
        send(null, get(receipts)).andExpect(status().isUnauthorized());
        send(null, post(receipts), valid).andExpect(status().isUnauthorized());

        send(admin, post(receipts), """
                {"senderName":" ","description":"One carton","itemCondition":"GOOD"}""")
                .andExpect(status().isBadRequest());
        send(admin, post(receipts), """
                {"senderName":"Acme Supplies","description":" ","itemCondition":"GOOD"}""")
                .andExpect(status().isBadRequest());
        send(admin, post(receipts), """
                {"senderName":"Acme Supplies","description":"One carton"}""")
                .andExpect(status().isBadRequest());
        send(admin, post(receipts), """
                {"senderName":"Acme Supplies","description":"One carton",
                 "itemCondition":"SCRATCHED"}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void documentUploadListAndDownload() throws Exception {
        String admin = register("Sd Doc", "sddoc", "+14155553111");
        String dispatcher = createUser(admin, "dispatcher@sddoc.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDDOC-D1", "+14155553112");
        long vehicleId = createVehicle(admin, "SDDOC-V1");
        String driver = createDriverUser(admin, "driver@sddoc.test", driverId);
        long shipmentId = createShipment(admin, "+14155553113").get("id").asLong();
        assign(admin, shipmentId, driverId, vehicleId);
        String documents = "/api/v1/shipments/" + shipmentId + "/documents";

        JsonNode proof = body(upload(driver, shipmentId, "DELIVERY_PROOF")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentType").value("DELIVERY_PROOF"))
                .andExpect(jsonPath("$.originalFileName").value("proof.png"))
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.fileSize").value(PNG.length))
                .andExpect(jsonPath("$.uploadedBy").exists()));
        long proofId = proof.get("id").asLong();
        assertEquals(shipmentId, proof.get("shipmentId").asLong());
        upload(admin, shipmentId, "INVOICE").andExpect(status().isCreated());
        // Drivers may only upload pickup/delivery proof and signatures.
        upload(driver, shipmentId, "INVOICE").andExpect(status().isForbidden());
        upload(driver, shipmentId, "CLAIM_PHOTO").andExpect(status().isForbidden());

        send(admin, get(documents)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        send(dispatcher, get(documents)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        send(driver, get(documents)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        var download = send(admin, get("/api/v1/documents/" + proofId + "/download"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertEquals("image/png", download.getContentType());
        String disposition = download.getHeader("Content-Disposition");
        assertTrue(disposition != null && disposition.contains("proof.png"));
        assertArrayEquals(PNG, download.getContentAsByteArray());
        send(driver, get("/api/v1/documents/" + proofId + "/download"))
                .andExpect(status().isOk());

        send(null, get(documents)).andExpect(status().isUnauthorized());
        upload(null, shipmentId, "DELIVERY_PROOF").andExpect(status().isUnauthorized());
        send(null, get("/api/v1/documents/" + proofId + "/download"))
                .andExpect(status().isUnauthorized());
        upload(admin, MISSING_ID, "DELIVERY_PROOF").andExpect(status().isNotFound());
        send(admin, get("/api/v1/shipments/" + MISSING_ID + "/documents"))
                .andExpect(status().isNotFound());
        send(admin, get("/api/v1/documents/" + MISSING_ID + "/download"))
                .andExpect(status().isNotFound());
    }

    @Test
    void documentUploadValidation() throws Exception {
        String admin = register("Sd Doc Valid", "sddocvalid", "+14155553121");
        long shipmentId = createShipment(admin, "+14155553122").get("id").asLong();

        uploadFile(admin, shipmentId, "DELIVERY_PROOF",
                new MockMultipartFile("file", "proof.png", "image/png", new byte[0]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("A non-empty file is required"));
        uploadFile(admin, shipmentId, "DELIVERY_PROOF",
                new MockMultipartFile("file", "notes.txt", "text/plain",
                        "hello".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Only JPG, JPEG, PNG, and PDF files are supported"));
        // Extension and content type agree, but the bytes are not really a PNG.
        uploadFile(admin, shipmentId, "DELIVERY_PROOF",
                new MockMultipartFile("file", "proof.png", "image/png",
                        "not-a-png".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("File content does not match its extension"));
        uploadFile(admin, shipmentId, "DELIVERY_PROOF",
                new MockMultipartFile("file", "proof.png", "text/plain", PNG))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("File content type does not match its extension"));
        upload(admin, shipmentId, "BOGUS").andExpect(status().isBadRequest());

        String documents = "/api/v1/shipments/" + shipmentId + "/documents";
        mockMvc.perform(multipart(documents)
                        .param("documentType", "DELIVERY_PROOF")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart(documents)
                        .file(new MockMultipartFile("file", "proof.png", "image/png", PNG))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());

        // A genuine PDF is accepted alongside images.
        uploadFile(admin, shipmentId, "PICKUP_PROOF",
                new MockMultipartFile("file", "label.pdf", "application/pdf",
                        "%PDF-1.4".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("application/pdf"));
        send(admin, get(documents)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void documentTenantIsolationAndDelete() throws Exception {
        String admin = register("Sd Doc Iso", "sddociso", "+14155553131");
        String otherAdmin = register("Sd Doc Iso B", "sddocisob", "+14155553132");
        String dispatcher = createUser(admin, "dispatcher@sddociso.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDDOCISO-D1", "+14155553133");
        long otherDriverId = createDriver(admin, "SDDOCISO-D2", "+14155553134");
        long vehicleId = createVehicle(admin, "SDDOCISO-V1");
        String driver = createDriverUser(admin, "driver@sddociso.test", driverId);
        String otherDriver = createDriverUser(admin, "driver2@sddociso.test", otherDriverId);
        long shipmentId = createShipment(admin, "+14155553135").get("id").asLong();
        assign(admin, shipmentId, driverId, vehicleId);
        long proofId = id(upload(admin, shipmentId, "DELIVERY_PROOF"));
        long signatureId = id(upload(admin, shipmentId, "SIGNATURE"));
        String documents = "/api/v1/shipments/" + shipmentId + "/documents";

        // Another tenant cannot list, download, delete or add documents.
        send(otherAdmin, get(documents)).andExpect(status().isNotFound());
        send(otherAdmin, get("/api/v1/documents/" + proofId + "/download"))
                .andExpect(status().isNotFound());
        send(otherAdmin, delete("/api/v1/documents/" + proofId))
                .andExpect(status().isNotFound());
        upload(otherAdmin, shipmentId, "DELIVERY_PROOF").andExpect(status().isNotFound());

        // An unassigned driver in the same company is refused as well.
        send(otherDriver, get(documents)).andExpect(status().isForbidden());
        send(otherDriver, get("/api/v1/documents/" + proofId + "/download"))
                .andExpect(status().isForbidden());
        upload(otherDriver, shipmentId, "DELIVERY_PROOF").andExpect(status().isForbidden());

        // Only the company admin may delete.
        send(dispatcher, delete("/api/v1/documents/" + signatureId))
                .andExpect(status().isForbidden());
        send(driver, delete("/api/v1/documents/" + signatureId))
                .andExpect(status().isForbidden());
        send(null, delete("/api/v1/documents/" + signatureId))
                .andExpect(status().isUnauthorized());
        send(admin, delete("/api/v1/documents/" + MISSING_ID))
                .andExpect(status().isNotFound());

        send(admin, delete("/api/v1/documents/" + signatureId))
                .andExpect(status().isNoContent());
        send(admin, get(documents)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        send(admin, get("/api/v1/documents/" + signatureId + "/download"))
                .andExpect(status().isNotFound());
        send(admin, delete("/api/v1/documents/" + signatureId))
                .andExpect(status().isNotFound());
    }

    @Test
    void proofOfDeliveryLifecycle() throws Exception {
        String admin = register("Sd Pod", "sdpod", "+14155553141");
        String otherAdmin = register("Sd Pod B", "sdpodb", "+14155553142");
        String dispatcher = createUser(admin, "dispatcher@sdpod.test", "DISPATCHER");
        long driverId = createDriver(admin, "SDPOD-D1", "+14155553143");
        long vehicleId = createVehicle(admin, "SDPOD-V1");
        String driver = createDriverUser(admin, "driver@sdpod.test", driverId);
        long shipmentId = createShipment(admin, "+14155553144").get("id").asLong();
        assign(admin, shipmentId, driverId, vehicleId);
        driveToOutForDelivery(driver, shipmentId);
        long proofId = id(upload(driver, shipmentId, "DELIVERY_PROOF"));
        long signatureId = id(upload(driver, shipmentId, "SIGNATURE"));
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver has no account\"}").andExpect(status().isOk());
        String pod = "/api/v1/shipments/" + shipmentId + "/proof-of-delivery";

        send(admin, get(pod)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Proof of delivery not found"));
        send(admin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\" \"}".formatted(proofId))
                .andExpect(status().isBadRequest());
        send(admin, post(pod), """
                {"deliveryDocumentId":%d,"recipientName":"Jane Receiver",
                 "deliveredAt":"2999-01-01T00:00:00Z"}""".formatted(proofId))
                .andExpect(status().isBadRequest());
        send(admin, post(pod), """
                {"deliveryDocumentId":%d,"recipientName":"Jane Receiver",
                 "latitude":19.07}""".formatted(proofId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Latitude and longitude must be provided together"));

        JsonNode created = body(send(admin, post(pod), """
                {"deliveryDocumentId":%d,"signatureDocumentId":%d,
                 "recipientName":"Jane Receiver","latitude":19.07,"longitude":72.87}"""
                .formatted(proofId, signatureId)).andExpect(status().isCreated()));
        assertEquals(shipmentId, created.get("shipmentId").asLong());
        assertEquals(proofId, created.get("deliveryDocumentId").asLong());
        assertEquals(signatureId, created.get("signatureDocumentId").asLong());
        assertEquals("Jane Receiver", created.get("recipientName").asText());

        // Delivery evidence cannot be deleted once the shipment is delivered.
        send(admin, delete("/api/v1/documents/" + proofId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Delivery evidence cannot be deleted after delivery"));

        send(driver, get(pod)).andExpect(status().isOk())
                .andExpect(jsonPath("$.recipientName").value("Jane Receiver"));
        send(dispatcher, get(pod)).andExpect(status().isOk());
        // A shipment gets exactly one proof of delivery.
        send(admin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(proofId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Proof of delivery already exists"));

        send(null, get(pod)).andExpect(status().isUnauthorized());
        send(null, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(proofId))
                .andExpect(status().isUnauthorized());
        send(otherAdmin, get(pod)).andExpect(status().isNotFound());
        send(otherAdmin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(proofId))
                .andExpect(status().isNotFound());
        send(admin, get("/api/v1/shipments/" + MISSING_ID + "/proof-of-delivery"))
                .andExpect(status().isNotFound());
    }

    @Test
    void proofOfDeliveryRejectsWrongDocumentsAndUndeliveredShipment() throws Exception {
        String admin = register("Sd Pod Wrong", "sdpodwrong", "+14155553151");
        long driverId = createDriver(admin, "SDPODWRONG-D1", "+14155553152");
        long otherDriverId = createDriver(admin, "SDPODWRONG-D2", "+14155553153");
        long vehicleId = createVehicle(admin, "SDPODWRONG-V1");
        String driver = createDriverUser(admin, "driver@sdpodwrong.test", driverId);
        String otherDriver = createDriverUser(admin, "driver2@sdpodwrong.test", otherDriverId);

        long undeliveredId = createShipment(admin, "+14155553154").get("id").asLong();
        long strayProofId = id(upload(admin, undeliveredId, "DELIVERY_PROOF"));
        send(admin, post("/api/v1/shipments/" + undeliveredId + "/proof-of-delivery"),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(strayProofId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Proof of delivery can only be recorded for delivered shipments"));

        long shipmentId = createShipment(admin, "+14155553155").get("id").asLong();
        assign(admin, shipmentId, driverId, vehicleId);
        driveToOutForDelivery(driver, shipmentId);
        long proofId = id(upload(driver, shipmentId, "DELIVERY_PROOF"));
        long signatureId = id(upload(driver, shipmentId, "SIGNATURE"));
        send(admin, post("/api/v1/shipments/" + shipmentId + "/delivery-exceptions"),
                "{\"reason\":\"Receiver has no account\"}").andExpect(status().isOk());
        String pod = "/api/v1/shipments/" + shipmentId + "/proof-of-delivery";

        // Documents must belong to this shipment and have the right type.
        send(admin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(strayProofId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error")
                        .value("Delivery proof document not found for this shipment"));
        send(admin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(signatureId))
                .andExpect(status().isNotFound());
        send(admin, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(MISSING_ID))
                .andExpect(status().isNotFound());
        send(admin, post(pod), """
                {"deliveryDocumentId":%d,"signatureDocumentId":%d,
                 "recipientName":"Jane Receiver"}""".formatted(proofId, proofId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error")
                        .value("Signature document not found for this shipment"));
        send(admin, post(pod), "{\"recipientName\":\"Jane Receiver\"}")
                .andExpect(status().isBadRequest());

        // An unassigned driver can neither read nor record the proof.
        send(otherDriver, get(pod)).andExpect(status().isForbidden());
        send(otherDriver, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(proofId))
                .andExpect(status().isForbidden());

        // The signature document is optional.
        send(driver, post(pod),
                "{\"deliveryDocumentId\":%d,\"recipientName\":\"Jane Receiver\"}"
                        .formatted(proofId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.signatureDocumentId").isEmpty());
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
                    && notification.hasNonNull("relatedId")
                    && notification.get("relatedId").asLong() == relatedId) {
                return notification.get("message").asText();
            }
        }
        return null;
    }

    private String register(String name, String slug, String companyPhone) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content("""
                                {"companyName":"%1$s","companyEmail":"office@%2$s.test",
                                 "companyPhone":"%3$s","address":"Main Road",
                                 "firstName":"Ada","lastName":"Admin",
                                 "email":"admin@%2$s.test","password":"password123"}"""
                                .formatted(name, slug, companyPhone)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private String createUser(String admin, String email, String role) throws Exception {
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Staff","email":"%s",
                 "password":"password123","role":"%s"}""".formatted(email, role))
                .andExpect(status().isCreated());
        return jwtService.generateToken(email);
    }

    private String createDriverUser(String admin, String email, long driverId) throws Exception {
        send(admin, post("/api/v1/users"), """
                {"firstName":"Dee","lastName":"Driver","email":"%s",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(email, driverId))
                .andExpect(status().isCreated());
        return jwtService.generateToken(email);
    }

    private long createDriver(String admin, String driverCode, String phoneNumber)
            throws Exception {
        return id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"%s","firstName":"Dee","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"LIC-%s",
                 "licenseExpiryDate":"%s"}"""
                .formatted(driverCode, phoneNumber, driverCode,
                        LocalDate.now().plusYears(1))));
    }

    private long createVehicle(String admin, String vehicleNumber) throws Exception {
        return id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"%s","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"REG-%s","insuranceExpiryDate":"%s"}"""
                .formatted(vehicleNumber, vehicleNumber, LocalDate.now().plusYears(1))));
    }

    private JsonNode createShipment(String admin, String customerPhone) throws Exception {
        return body(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane Receiver","customerPhone":"%s",
                 "pickupAddress":"10 Pickup Road","deliveryAddress":"25 Delivery Avenue",
                 "weight":10}""".formatted(customerPhone))
                .andExpect(status().isCreated()));
    }

    private ResultActions assign(String admin, long shipmentId, long driverId, long vehicleId)
            throws Exception {
        return send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isOk());
    }

    private void driveToOutForDelivery(String driver, long shipmentId) throws Exception {
        for (String next : new String[] {"ACCEPTED", "PICKED_UP", "IN_TRANSIT",
                "OUT_FOR_DELIVERY"}) {
            move(driver, shipmentId, next).andExpect(status().isOk());
        }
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

    private ResultActions move(String token, long shipmentId, String next) throws Exception {
        return send(token, patch("/api/v1/shipments/" + shipmentId + "/status"),
                "{\"status\":\"%s\"}".formatted(next));
    }

    private ResultActions upload(String token, long shipmentId, String type) throws Exception {
        return uploadFile(token, shipmentId, type,
                new MockMultipartFile("file", "proof.png", "image/png", PNG));
    }

    private ResultActions uploadFile(String token, long shipmentId, String type,
                                     MockMultipartFile file) throws Exception {
        org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder request =
                multipart("/api/v1/shipments/" + shipmentId + "/documents")
                        .file(file)
                        .param("documentType", type);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long id(ResultActions result) throws Exception {
        return body(result.andExpect(status().is2xxSuccessful())).get("id").asLong();
    }
}
