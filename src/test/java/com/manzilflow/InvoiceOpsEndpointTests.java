package com.manzilflow;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzilflow.security.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for InvoiceController (8 endpoints) and OpsController
 * (14 endpoints: NDR, COD, rate cards). Money expectations are derived from
 * InvoiceService / OpsService: a supplied taxRate wins over a supplied tax
 * amount, tax = amount * taxRate / 100 rounded HALF_UP to 2dp, the test
 * profile defaults are tax rate 0 / currency USD / 30 payment terms, and a
 * quote charge is base + perKg*weight + perKm*distance rounded HALF_UP.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:invoiceops;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class InvoiceOpsEndpointTests {

    private static final long UNKNOWN = 999_999L;

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    // ---------------------------------------------------------------- invoices

    @Test
    void invoiceCreateComputesTaxFromRateAndDefaults() throws Exception {
        Seed seed = seed("invcreate", 1);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        // taxRate wins over the explicit tax of 1: 1000 * 18% = 180.
        JsonNode main = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":1000,"tax":1,"taxRate":18,
                 "currencyCode":"inr","paymentTermsDays":15}"""
                .formatted(seed.shipmentId(), today))
                .andExpect(status().isCreated()));
        assertTrue(main.get("invoiceNumber").asText().startsWith("INV-"));
        assertEquals(seed.shipmentId(), main.get("shipmentId").asLong());
        assertEquals("INR", main.get("currencyCode").asText());
        assertEquals(15, main.get("paymentTermsDays").asInt());
        assertEquals(today.plusDays(15).toString(), main.get("dueDate").asText());
        assertEquals("PENDING", main.get("paymentStatus").asText());
        assertMoney(main, "amount", 1000);
        assertMoney(main, "tax", 180);
        assertMoney(main, "taxRate", 18);
        assertMoney(main, "totalAmount", 1180);
        assertMoney(main, "paidAmount", 0);
        assertMoney(main, "balanceDue", 1180);

        // No tax, taxRate, currency or terms: defaults 0% / USD / 30 days.
        JsonNode defaults = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":200}"""
                .formatted(shipment(seed.admin(), "+14155561001"), today))
                .andExpect(status().isCreated()));
        assertEquals("USD", defaults.get("currencyCode").asText());
        assertEquals(30, defaults.get("paymentTermsDays").asInt());
        assertEquals(today.plusDays(30).toString(), defaults.get("dueDate").asText());
        assertMoney(defaults, "taxRate", 0);
        assertMoney(defaults, "tax", 0);
        assertMoney(defaults, "totalAmount", 200);

        // Explicit tax only: taxRate stays null, total = amount + tax.
        JsonNode explicitTax = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":500,"tax":25}"""
                .formatted(shipment(seed.admin(), "+14155561002"), today))
                .andExpect(status().isCreated()));
        assertTrue(explicitTax.get("taxRate").isNull());
        assertMoney(explicitTax, "tax", 25);
        assertMoney(explicitTax, "totalAmount", 525);

        // Tax rounding: 333.33 * 18% = 59.9994 -> 60.00 (HALF_UP, 2dp).
        JsonNode rounded = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":333.33,"taxRate":18}"""
                .formatted(shipment(seed.admin(), "+14155561003"), today))
                .andExpect(status().isCreated()));
        assertMoney(rounded, "tax", 60);
        assertMoney(rounded, "totalAmount", 393.33);

        // Smallest valid amount.
        JsonNode tiny = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":0.01,"taxRate":0}"""
                .formatted(shipment(seed.admin(), "+14155561004"), today))
                .andExpect(status().isCreated()));
        assertMoney(tiny, "totalAmount", 0.01);
        assertMoney(tiny, "balanceDue", 0.01);

        // Staff can list and read; a driver cannot.
        send(seed.admin(), get("/api/v1/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        send(seed.dispatcher(), get("/api/v1/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        send(seed.dispatcher(), get("/api/v1/invoices/" + main.get("id").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceNumber")
                        .value(main.get("invoiceNumber").asText()));
        send(seed.driver(), get("/api/v1/invoices")).andExpect(status().isForbidden());
        send(seed.driver(), get("/api/v1/invoices/" + main.get("id").asLong()))
                .andExpect(status().isForbidden());
    }

    @Test
    void invoiceCreateRejectsInvalidDuplicateCancelledAndForeignShipment()
            throws Exception {
        Seed seed = seed("invvalid", 2);
        String otherAdmin = register("Invvalid Other", "invvalidother", 102);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long shipmentId = seed.shipmentId();
        String base = "\"shipmentId\":%d,\"invoiceDate\":\"%s\"".formatted(shipmentId, today);

        String[] invalid = {
                "{%s,\"amount\":0}".formatted(base),
                "{%s,\"amount\":-5}".formatted(base),
                "{%s,\"amount\":10.123}".formatted(base),
                "{%s,\"amount\":100,\"tax\":-1}".formatted(base),
                "{%s,\"amount\":100,\"taxRate\":101}".formatted(base),
                "{%s,\"amount\":100,\"taxRate\":-1}".formatted(base),
                "{%s,\"amount\":100,\"currencyCode\":\"IN\"}".formatted(base),
                "{%s,\"amount\":100,\"currencyCode\":\"ZZZ\"}".formatted(base),
                "{%s,\"amount\":100,\"paymentTermsDays\":366}".formatted(base),
                "{%s,\"amount\":100,\"paymentTermsDays\":-1}".formatted(base),
                "{\"invoiceDate\":\"%s\",\"amount\":100}".formatted(today),
                "{\"shipmentId\":%d,\"amount\":100}".formatted(shipmentId),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\"}".formatted(shipmentId, today),
                // Due date before the invoice date.
                "{%s,\"amount\":100,\"dueDate\":\"%s\"}"
                        .formatted(base, today.minusDays(1)),
                // Due date that disagrees with invoice date + terms.
                "{%s,\"amount\":100,\"dueDate\":\"%s\",\"paymentTermsDays\":15}"
                        .formatted(base, today.plusDays(10)),
        };
        for (String payload : invalid) {
            send(seed.admin(), post("/api/v1/invoices"), payload)
                    .andExpect(status().isBadRequest());
        }

        // Unknown shipment, and shipments owned by another company, are 404.
        send(seed.admin(), post("/api/v1/invoices"),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                        .formatted(UNKNOWN, today))
                .andExpect(status().isNotFound());
        long foreignShipment = shipment(otherAdmin, "+14155561011");
        send(seed.admin(), post("/api/v1/invoices"),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                        .formatted(foreignShipment, today))
                .andExpect(status().isNotFound());
        send(otherAdmin, post("/api/v1/invoices"),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                        .formatted(shipmentId, today))
                .andExpect(status().isNotFound());

        // A cancelled shipment cannot be invoiced.
        long cancelled = shipment(seed.admin(), "+14155561012");
        move(seed.admin(), cancelled, "CANCELLED").andExpect(status().isOk());
        send(seed.admin(), post("/api/v1/invoices"),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                        .formatted(cancelled, today))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Cannot invoice a cancelled shipment"));

        // The failed attempts above created nothing; a valid create succeeds
        // and a second invoice for the same shipment conflicts.
        send(seed.admin(), post("/api/v1/invoices"),
                "{%s,\"amount\":100}".formatted(base))
                .andExpect(status().isCreated());
        send(seed.admin(), post("/api/v1/invoices"),
                "{%s,\"amount\":100}".formatted(base))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("Shipment already has an invoice"));
        send(seed.admin(), get("/api/v1/invoices"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void invoicePdfBytesContentTypeAndAccess() throws Exception {
        Seed seed = seed("invpdf", 3);
        String otherAdmin = register("Invpdf Other", "invpdfother", 103);
        JsonNode invoice = body(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":1000,"taxRate":18}"""
                .formatted(seed.shipmentId(), LocalDate.now(ZoneOffset.UTC)))
                .andExpect(status().isCreated()));
        long invoiceId = invoice.get("id").asLong();
        String pdf = "/api/v1/invoices/" + invoiceId + "/pdf";

        var response = send(seed.admin(), get(pdf)).andExpect(status().isOk())
                .andReturn().getResponse();
        assertTrue(response.getContentType().startsWith("application/pdf"),
                response.getContentType());
        String disposition = response.getHeader("Content-Disposition");
        assertTrue(disposition != null && disposition.contains("attachment")
                        && disposition.contains(invoice.get("invoiceNumber").asText() + ".pdf"),
                String.valueOf(disposition));
        byte[] bytes = response.getContentAsByteArray();
        assertTrue(bytes.length > 100, "pdf bytes: " + bytes.length);
        assertEquals("%PDF", new String(bytes, 0, 4, StandardCharsets.US_ASCII));

        // Dispatcher may download the same stored copy; others may not.
        byte[] dispatcherBytes = send(seed.dispatcher(), get(pdf))
                .andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsByteArray();
        assertEquals(bytes.length, dispatcherBytes.length);
        send(seed.driver(), get(pdf)).andExpect(status().isForbidden());
        send(null, get(pdf)).andExpect(status().isUnauthorized());
        send(otherAdmin, get(pdf)).andExpect(status().isNotFound());
        send(seed.admin(), get("/api/v1/invoices/" + UNKNOWN + "/pdf"))
                .andExpect(status().isNotFound());
    }

    @Test
    void invoicePartialPaymentsOverpaymentAndPaidGuard() throws Exception {
        Seed seed = seed("invpay", 4);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long invoiceId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":1000,"taxRate":18,
                 "currencyCode":"INR"}""".formatted(seed.shipmentId(), today)));
        String payments = "/api/v1/invoices/" + invoiceId + "/payments";
        String yesterday = today.minusDays(1).toString();

        send(seed.dispatcher(), get(payments)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String[] invalid = {
                "{\"amount\":0,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday),
                "{\"amount\":-10,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday),
                "{\"amount\":10.123,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday),
                // Future payment date (@PastOrPresent); +2 days stays future
                // whatever the JVM zone is relative to UTC.
                "{\"amount\":10,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(today.plusDays(2)),
                "{\"amount\":10,\"paymentDate\":\"%s\"}".formatted(yesterday),
                "{\"amount\":10,\"paymentDate\":\"%s\",\"paymentMethod\":\"BITCOIN\"}"
                        .formatted(yesterday),
                // Overpayment of the 1180 total.
                "{\"amount\":1180.01,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday),
        };
        for (String payload : invalid) {
            send(seed.admin(), post(payments), payload)
                    .andExpect(status().isBadRequest());
        }
        send(seed.dispatcher(), post(payments),
                "{\"amount\":10,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday))
                .andExpect(status().isForbidden());
        send(seed.driver(), post(payments),
                "{\"amount\":10,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday))
                .andExpect(status().isForbidden());

        JsonNode first = body(send(seed.admin(), post(payments), """
                {"amount":500,"paymentDate":"%s","paymentMethod":"CASH",
                 "reference":" cash-1 "}""".formatted(yesterday))
                .andExpect(status().isCreated()));
        assertTrue(first.get("receiptNumber").asText().startsWith("RCP-"));
        assertEquals(invoiceId, first.get("invoiceId").asLong());
        assertEquals("INR", first.get("currencyCode").asText());
        assertEquals("CASH", first.get("paymentMethod").asText());
        assertEquals("cash-1", first.get("reference").asText());
        assertTrue(!first.get("recordedByUserId").isNull());
        assertMoney(first, "amount", 500);

        JsonNode afterFirst = body(send(seed.admin(),
                get("/api/v1/invoices/" + invoiceId)));
        assertEquals("PARTIALLY_PAID", afterFirst.get("paymentStatus").asText());
        assertMoney(afterFirst, "paidAmount", 500);
        assertMoney(afterFirst, "balanceDue", 680);
        JsonNode listed = body(send(seed.admin(), get("/api/v1/invoices"))).get(0);
        assertMoney(listed, "paidAmount", 500);
        assertMoney(listed, "balanceDue", 680);

        // One cent over the outstanding 680 is rejected; exactly 680 settles.
        send(seed.admin(), post(payments),
                "{\"amount\":680.01,\"paymentDate\":\"%s\",\"paymentMethod\":\"CARD\"}"
                        .formatted(yesterday))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Payment exceeds the outstanding invoice balance"));
        send(seed.admin(), post(payments),
                "{\"amount\":680,\"paymentDate\":\"%s\",\"paymentMethod\":\"BANK_TRANSFER\"}"
                        .formatted(yesterday))
                .andExpect(status().isCreated());
        JsonNode settled = body(send(seed.admin(),
                get("/api/v1/invoices/" + invoiceId)));
        assertEquals("PAID", settled.get("paymentStatus").asText());
        assertMoney(settled, "paidAmount", 1180);
        assertMoney(settled, "balanceDue", 0);

        send(seed.admin(), post(payments),
                "{\"amount\":1,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invoice is already paid"));

        JsonNode receipts = body(send(seed.dispatcher(), get(payments)));
        assertEquals(2, receipts.size());
        assertMoney(receipts.get(0), "amount", 500);
        assertMoney(receipts.get(1), "amount", 680);
        send(seed.driver(), get(payments)).andExpect(status().isForbidden());
        send(seed.admin(), get("/api/v1/invoices/" + UNKNOWN + "/payments"))
                .andExpect(status().isNotFound());
        send(seed.admin(), post("/api/v1/invoices/" + UNKNOWN + "/payments"),
                "{\"amount\":1,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(yesterday))
                .andExpect(status().isNotFound());
    }

    @Test
    void invoicePaymentStatusTransitionsAndManualSettlement() throws Exception {
        Seed seed = seed("invstatus", 5);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long invoiceId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100,"taxRate":18}"""
                .formatted(seed.shipmentId(), today)));
        String status = "/api/v1/invoices/" + invoiceId + "/payment-status";

        // Only PENDING/PARTIALLY_PAID -> OVERDUE, or anything unpaid -> PAID.
        for (String next : new String[] {"PENDING", "PARTIALLY_PAID"}) {
            send(seed.admin(), patch(status), "{\"status\":\"%s\"}".formatted(next))
                    .andExpect(status().isBadRequest());
        }
        send(seed.admin(), patch(status), "{\"status\":\"FOO\"}")
                .andExpect(status().isBadRequest());
        send(seed.admin(), patch(status), "{}").andExpect(status().isBadRequest());
        send(seed.admin(), patch("/api/v1/invoices/" + UNKNOWN + "/payment-status"),
                "{\"status\":\"PAID\"}").andExpect(status().isNotFound());
        send(seed.dispatcher(), patch(status), "{\"status\":\"PAID\"}")
                .andExpect(status().isForbidden());

        send(seed.admin(), patch(status), "{\"status\":\"OVERDUE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("OVERDUE"));
        send(seed.admin(), patch(status), "{\"status\":\"OVERDUE\"}")
                .andExpect(status().isBadRequest());

        // A partial payment on a not-yet-due invoice clears manual OVERDUE.
        send(seed.admin(), post("/api/v1/invoices/" + invoiceId + "/payments"),
                "{\"amount\":18,\"paymentDate\":\"%s\",\"paymentMethod\":\"CASH\"}"
                        .formatted(today.minusDays(1)))
                .andExpect(status().isCreated());
        JsonNode partial = body(send(seed.admin(),
                get("/api/v1/invoices/" + invoiceId)));
        assertEquals("PARTIALLY_PAID", partial.get("paymentStatus").asText());
        assertMoney(partial, "balanceDue", 100);

        // Marking PAID records the outstanding 100 as a MANUAL payment.
        JsonNode paid = body(send(seed.admin(), patch(status),
                "{\"status\":\"PAID\"}").andExpect(status().isOk()));
        assertEquals("PAID", paid.get("paymentStatus").asText());
        assertMoney(paid, "paidAmount", 118);
        assertMoney(paid, "balanceDue", 0);
        JsonNode receipts = body(send(seed.admin(),
                get("/api/v1/invoices/" + invoiceId + "/payments")));
        assertEquals(2, receipts.size());
        assertEquals("MANUAL", receipts.get(1).get("paymentMethod").asText());
        assertEquals("Marked paid through status endpoint",
                receipts.get(1).get("reference").asText());
        assertMoney(receipts.get(1), "amount", 100);

        for (String next : new String[] {"PAID", "OVERDUE", "PENDING"}) {
            send(seed.admin(), patch(status), "{\"status\":\"%s\"}".formatted(next))
                    .andExpect(status().isBadRequest());
        }

        // An invoice already past its due date goes OVERDUE on part payment,
        // and can still be settled through the status endpoint.
        long overdueId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":200,"paymentTermsDays":30}"""
                .formatted(shipment(seed.admin(), "+14155561021"),
                        today.minusDays(40))));
        send(seed.admin(), post("/api/v1/invoices/" + overdueId + "/payments"),
                "{\"amount\":50,\"paymentDate\":\"%s\",\"paymentMethod\":\"CARD\"}"
                        .formatted(today.minusDays(1)))
                .andExpect(status().isCreated());
        JsonNode overdue = body(send(seed.admin(),
                get("/api/v1/invoices/" + overdueId)));
        assertEquals("OVERDUE", overdue.get("paymentStatus").asText());
        assertMoney(overdue, "balanceDue", 150);
        JsonNode settledOverdue = body(send(seed.admin(),
                patch("/api/v1/invoices/" + overdueId + "/payment-status"),
                "{\"status\":\"PAID\"}").andExpect(status().isOk()));
        assertEquals("PAID", settledOverdue.get("paymentStatus").asText());
        assertMoney(settledOverdue, "paidAmount", 200);
        assertMoney(settledOverdue, "balanceDue", 0);
    }

    @Test
    void invoiceTenantIsolationNotFoundAndUnauthenticated() throws Exception {
        Seed seed = seed("invtenant", 6);
        String otherAdmin = register("Invtenant Other", "invtenantother", 106);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long invoiceId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100}"""
                .formatted(seed.shipmentId(), today)));
        String invoice = "/api/v1/invoices/" + invoiceId;
        String payment = ("{\"amount\":10,\"paymentDate\":\"%s\","
                + "\"paymentMethod\":\"CASH\"}").formatted(today.minusDays(1));

        send(otherAdmin, get("/api/v1/invoices")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(otherAdmin, get(invoice)).andExpect(status().isNotFound());
        send(otherAdmin, get(invoice + "/pdf")).andExpect(status().isNotFound());
        send(otherAdmin, get(invoice + "/payments")).andExpect(status().isNotFound());
        send(otherAdmin, get(invoice + "/history")).andExpect(status().isNotFound());
        send(otherAdmin, patch(invoice + "/payment-status"),
                "{\"status\":\"PAID\"}").andExpect(status().isNotFound());
        send(otherAdmin, post(invoice + "/payments"), payment)
                .andExpect(status().isNotFound());

        String unknown = "/api/v1/invoices/" + UNKNOWN;
        send(seed.admin(), get(unknown)).andExpect(status().isNotFound());
        send(seed.admin(), get(unknown + "/history")).andExpect(status().isNotFound());
        send(seed.admin(), patch(unknown + "/payment-status"),
                "{\"status\":\"OVERDUE\"}").andExpect(status().isNotFound());

        send(null, get("/api/v1/invoices")).andExpect(status().isUnauthorized());
        send(null, get(invoice)).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/invoices"),
                "{\"shipmentId\":%d,\"invoiceDate\":\"%s\",\"amount\":100}"
                        .formatted(seed.shipmentId(), today))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invoiceHistoryAndPaymentReceiptOrdering() throws Exception {
        Seed seed = seed("invhistory", 7);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long invoiceId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":500,"taxRate":18}"""
                .formatted(seed.shipmentId(), today)));
        String payments = "/api/v1/invoices/" + invoiceId + "/payments";

        JsonNode firstRecorded = body(send(seed.admin(), post(payments), """
                {"amount":300,"paymentDate":"%s","paymentMethod":"CASH",
                 "reference":"  "}""".formatted(today.minusDays(2)))
                .andExpect(status().isCreated()));
        assertTrue(firstRecorded.get("reference").isNull());
        // Backdated: recorded second but listed first (paymentDate, then id).
        JsonNode backdated = body(send(seed.admin(), post(payments), """
                {"amount":200,"paymentDate":"%s","paymentMethod":"CHEQUE",
                 "reference":"chq-9"}""".formatted(today.minusDays(5)))
                .andExpect(status().isCreated()));

        JsonNode receipts = body(send(seed.admin(), get(payments)));
        assertEquals(2, receipts.size());
        assertMoney(receipts.get(0), "amount", 200);
        assertEquals("chq-9", receipts.get(0).get("reference").asText());
        assertMoney(receipts.get(1), "amount", 300);

        JsonNode invoice = body(send(seed.admin(),
                get("/api/v1/invoices/" + invoiceId)));
        assertEquals("PARTIALLY_PAID", invoice.get("paymentStatus").asText());
        assertMoney(invoice, "totalAmount", 590);
        assertMoney(invoice, "paidAmount", 500);
        assertMoney(invoice, "balanceDue", 90);

        // History is newest first, with the receipt number as payment detail.
        JsonNode history = body(send(seed.dispatcher(),
                get("/api/v1/invoices/" + invoiceId + "/history")));
        assertEquals(3, history.size());
        assertEquals("PAYMENT_RECORDED", history.get(0).get("action").asText());
        assertEquals("PARTIALLY_PAID", history.get(0).get("oldStatus").asText());
        assertEquals("PARTIALLY_PAID", history.get(0).get("newStatus").asText());
        assertEquals(backdated.get("receiptNumber").asText(),
                history.get(0).get("details").asText());
        assertEquals("PAYMENT_RECORDED", history.get(1).get("action").asText());
        assertEquals("PENDING", history.get(1).get("oldStatus").asText());
        assertEquals(firstRecorded.get("receiptNumber").asText(),
                history.get(1).get("details").asText());
        assertEquals("CREATED", history.get(2).get("action").asText());
        assertTrue(history.get(2).get("oldStatus").isNull());
        assertEquals("PENDING", history.get(2).get("newStatus").asText());
        assertTrue(!history.get(2).get("actorUserId").isNull());
        assertTrue(!history.get(2).get("changedAt").isNull());

        send(seed.driver(), get("/api/v1/invoices/" + invoiceId + "/history"))
                .andExpect(status().isForbidden());
        send(null, get("/api/v1/invoices/" + invoiceId + "/history"))
                .andExpect(status().isUnauthorized());
    }

    // --------------------------------------------------------------------- NDR

    @Test
    void failedAttemptNdrListResolveAndResolveTwice() throws Exception {
        Seed seed = seed("ndrflow", 8);
        String otherAdmin = register("Ndrflow Other", "ndrflowother", 108);
        outForDelivery(seed);
        String attempt = "/api/v1/shipments/" + seed.shipmentId() + "/failed-attempt";
        String reattempt = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();

        send(seed.admin(), post(attempt), "{\"reason\":\"NOT_HOME\"}")
                .andExpect(status().isForbidden());
        send(seed.dispatcher(), post(attempt), "{\"reason\":\"NOT_HOME\"}")
                .andExpect(status().isForbidden());
        send(null, post(attempt), "{\"reason\":\"NOT_HOME\"}")
                .andExpect(status().isUnauthorized());
        send(seed.driver(), post(attempt), "{\"note\":\"no reason\"}")
                .andExpect(status().isBadRequest());
        send(seed.driver(), post(attempt), "{\"reason\":\"VANISHED\"}")
                .andExpect(status().isBadRequest());

        JsonNode reported = body(send(seed.driver(), post(attempt), """
                {"reason":"NOT_HOME","note":"Gate locked","reattemptOn":"%s"}"""
                .formatted(reattempt)).andExpect(status().isCreated()));
        long attemptId = reported.get("id").asLong();
        assertEquals(seed.shipmentId(), reported.get("shipmentId").asLong());
        assertEquals("NOT_HOME", reported.get("reason").asText());
        assertEquals("Gate locked", reported.get("note").asText());
        assertEquals(reattempt, reported.get("reattemptOn").asText());
        assertEquals("Dee Driver", reported.get("driverName").asText());
        assertEquals(1, reported.get("attemptCount").asLong());
        assertEquals(false, reported.get("returnRecommended").asBoolean());
        assertEquals(false, reported.get("resolved").asBoolean());

        JsonNode open = body(send(seed.dispatcher(), get("/api/v1/ndr"))
                .andExpect(status().isOk()));
        assertEquals(1, open.size());
        assertEquals(attemptId, open.get(0).get("id").asLong());
        send(seed.driver(), get("/api/v1/ndr")).andExpect(status().isForbidden());
        send(otherAdmin, get("/api/v1/ndr")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(otherAdmin, post("/api/v1/ndr/" + attemptId + "/resolve"),
                "{\"note\":\"not yours\"}").andExpect(status().isNotFound());
        send(seed.admin(), post("/api/v1/ndr/" + UNKNOWN + "/resolve"),
                "{\"note\":\"ghost\"}").andExpect(status().isNotFound());
        send(seed.driver(), post("/api/v1/ndr/" + attemptId + "/resolve"),
                "{\"note\":\"driver cannot\"}").andExpect(status().isForbidden());

        JsonNode resolved = body(send(seed.dispatcher(),
                post("/api/v1/ndr/" + attemptId + "/resolve"),
                "{\"note\":\"Customer called back\"}")
                .andExpect(status().isOk()));
        assertEquals(true, resolved.get("resolved").asBoolean());
        assertEquals("Customer called back",
                resolved.get("resolutionNote").asText());
        send(seed.admin(), get("/api/v1/ndr"))
                .andExpect(jsonPath("$.length()").value(0));

        // Resolving again conflicts and leaves the original resolution intact.
        send(seed.admin(), post("/api/v1/ndr/" + attemptId + "/resolve"),
                "{\"note\":\"second resolve\",\"reattemptOn\":\"%s\"}"
                        .formatted(LocalDate.now(ZoneOffset.UTC).plusDays(3)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("This attempt is already resolved"));
        send(seed.admin(), get("/api/v1/ndr"))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void failedAttemptRequiresAssignedDriverAndTransitStatus() throws Exception {
        Seed seed = seed("ndrguard", 9);
        Seed other = seed("ndrguardother", 109);
        String attempt = "/api/v1/shipments/" + seed.shipmentId() + "/failed-attempt";
        String payload = "{\"reason\":\"PHONE_UNREACHABLE\"}";

        // Assigned but not yet moving: ASSIGNED, ACCEPTED and PICKED_UP all
        // reject; only IN_TRANSIT / OUT_FOR_DELIVERY accept a failed attempt.
        send(seed.driver(), post(attempt), payload).andExpect(status().isBadRequest());
        move(seed.driver(), seed.shipmentId(), "ACCEPTED").andExpect(status().isOk());
        send(seed.driver(), post(attempt), payload).andExpect(status().isBadRequest());
        move(seed.driver(), seed.shipmentId(), "PICKED_UP").andExpect(status().isOk());
        send(seed.driver(), post(attempt), payload).andExpect(status().isBadRequest());
        move(seed.driver(), seed.shipmentId(), "IN_TRANSIT").andExpect(status().isOk());
        send(seed.driver(), post(attempt), payload).andExpect(status().isCreated())
                .andExpect(jsonPath("$.attemptCount").value(1));

        // Unassigned shipment and another company's driver both see 404,
        // as does an unknown shipment id.
        long unassigned = shipment(seed.admin(), "+14155561031");
        send(seed.driver(), post("/api/v1/shipments/" + unassigned + "/failed-attempt"),
                payload).andExpect(status().isNotFound());
        send(other.driver(), post(attempt), payload).andExpect(status().isNotFound());
        send(seed.driver(), post("/api/v1/shipments/" + UNKNOWN + "/failed-attempt"),
                payload).andExpect(status().isNotFound());

        // Once cancelled, the assigned driver can no longer report attempts.
        move(seed.admin(), seed.shipmentId(), "CANCELLED").andExpect(status().isOk());
        send(seed.driver(), post(attempt), payload).andExpect(status().isBadRequest());
    }

    @Test
    void ndrOpenListFilteringAttemptCountAndReturnFlag() throws Exception {
        Seed seed = seed("ndrlist", 10);
        outForDelivery(seed);
        String attempt = "/api/v1/shipments/" + seed.shipmentId() + "/failed-attempt";

        long[] attemptIds = new long[3];
        String[] reasons = {"NOT_HOME", "REFUSED", "RESCHEDULE_REQUESTED"};
        for (int i = 0; i < reasons.length; i++) {
            JsonNode reported = body(send(seed.driver(), post(attempt),
                    "{\"reason\":\"%s\"}".formatted(reasons[i]))
                    .andExpect(status().isCreated()));
            attemptIds[i] = reported.get("id").asLong();
            assertEquals(i + 1, reported.get("attemptCount").asLong());
            assertEquals(i == 2, reported.get("returnRecommended").asBoolean());
        }

        // Every open row reports the shipment's total attempt count (3), so
        // returnRecommended is set on all of them, not just the third.
        JsonNode open = body(send(seed.admin(), get("/api/v1/ndr")));
        assertEquals(3, open.size());
        for (JsonNode row : open) {
            assertEquals(3, row.get("attemptCount").asLong());
            assertEquals(true, row.get("returnRecommended").asBoolean());
            assertEquals(false, row.get("resolved").asBoolean());
        }

        send(seed.admin(), post("/api/v1/ndr/" + attemptIds[1] + "/resolve"),
                "{\"note\":\"sorted\"}").andExpect(status().isOk());
        send(seed.admin(), get("/api/v1/ndr"))
                .andExpect(jsonPath("$.length()").value(2));

        // Cancelling the shipment drops its unresolved attempts from the
        // open list (only ACTIVE shipment statuses are listed)...
        move(seed.admin(), seed.shipmentId(), "CANCELLED").andExpect(status().isOk());
        send(seed.admin(), get("/api/v1/ndr"))
                .andExpect(jsonPath("$.length()").value(0));
        // ...but resolving one afterwards still succeeds (no status guard).
        send(seed.admin(), post("/api/v1/ndr/" + attemptIds[0] + "/resolve"),
                "{\"note\":\"after cancel\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.resolved").value(true));
    }

    // --------------------------------------------------------------------- COD

    @Test
    void codLifecycleCollectHandoverRemit() throws Exception {
        Seed seed = seed("codflow", 11);
        outForDelivery(seed);
        String cod = "/api/v1/cod/shipments/" + seed.shipmentId();

        JsonNode set = body(send(seed.dispatcher(), put(cod),
                "{\"amount\":250.50}").andExpect(status().isOk()));
        long codId = set.get("id").asLong();
        assertEquals(seed.shipmentId(), set.get("shipmentId").asLong());
        assertEquals("TO_COLLECT", set.get("status").asText());
        assertTrue(set.get("driverName").isNull());
        assertTrue(set.get("collectedAt").isNull());
        assertMoney(set, "amount", 250.50);

        // Amount can be corrected before collection; 300.005 rounds HALF_UP.
        JsonNode corrected = body(send(seed.admin(), put(cod),
                "{\"amount\":300.005}").andExpect(status().isOk()));
        assertEquals(codId, corrected.get("id").asLong());
        assertMoney(corrected, "amount", 300.01);

        send(seed.admin(), get("/api/v1/cod")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("TO_COLLECT"));
        send(seed.dispatcher(), get("/api/v1/cod")).andExpect(status().isOk());
        send(seed.driver(), get("/api/v1/cod")).andExpect(status().isForbidden());
        send(seed.driver(), get("/api/v1/cod/mine")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        send(seed.admin(), post(cod + "/collect")).andExpect(status().isForbidden());
        JsonNode collected = body(send(seed.driver(), post(cod + "/collect"))
                .andExpect(status().isOk()));
        assertEquals("COLLECTED", collected.get("status").asText());
        assertEquals("Dee Driver", collected.get("driverName").asText());
        assertTrue(!collected.get("collectedAt").isNull());
        assertMoney(collected, "amount", 300.01);

        JsonNode mine = body(send(seed.driver(), get("/api/v1/cod/mine")));
        assertEquals(1, mine.size());
        assertEquals(codId, mine.get(0).get("id").asLong());
        // Collecting twice and re-pricing after collection are both rejected.
        send(seed.driver(), post(cod + "/collect")).andExpect(status().isBadRequest());
        send(seed.admin(), put(cod), "{\"amount\":1}")
                .andExpect(status().isBadRequest());

        JsonNode handedOver = body(send(seed.dispatcher(),
                post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isOk()));
        assertEquals("HANDED_OVER", handedOver.get("status").asText());
        assertTrue(!handedOver.get("handedOverAt").isNull());
        send(seed.driver(), get("/api/v1/cod/mine"))
                .andExpect(jsonPath("$.length()").value(0));
        // Handover is idempotent: a repeat is a 200 no-op, not an error.
        send(seed.admin(), post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HANDED_OVER"));

        send(seed.admin(), post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"  \"}").andExpect(status().isBadRequest());
        send(seed.admin(), post("/api/v1/cod/" + codId + "/remit"), "{}")
                .andExpect(status().isBadRequest());
        JsonNode remitted = body(send(seed.admin(),
                post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"UTR-1\"}").andExpect(status().isOk()));
        assertEquals("REMITTED", remitted.get("status").asText());
        assertEquals("UTR-1", remitted.get("remittanceRef").asText());
        assertTrue(!remitted.get("remittedAt").isNull());

        // Remitting again conflicts; the original reference/timestamp stand.
        send(seed.admin(), post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"UTR-2\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("Cash was already remitted for this shipment"));
        send(seed.admin(), get("/api/v1/cod"))
                .andExpect(jsonPath("$[0].status").value("REMITTED"))
                .andExpect(jsonPath("$[0].remittanceRef").value("UTR-1"))
                .andExpect(jsonPath("$[0].remittedAt").isNotEmpty());
    }

    @Test
    void codStateViolationsValidationAndTenantIsolation() throws Exception {
        Seed seed = seed("codguard", 12);
        String otherAdmin = register("Codguard Other", "codguardother", 112);
        String cod = "/api/v1/cod/shipments/" + seed.shipmentId();

        // Nothing to collect until staff set an amount.
        send(seed.driver(), post(cod + "/collect")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("This shipment has no cash on delivery"));

        for (String payload : new String[] {
                "{\"amount\":0}", "{\"amount\":-50}", "{\"amount\":0.001}", "{}"}) {
            send(seed.admin(), put(cod), payload).andExpect(status().isBadRequest());
        }
        send(seed.driver(), put(cod), "{\"amount\":100}")
                .andExpect(status().isForbidden());
        send(null, put(cod), "{\"amount\":100}").andExpect(status().isUnauthorized());
        send(seed.admin(), put("/api/v1/cod/shipments/" + UNKNOWN),
                "{\"amount\":100}").andExpect(status().isNotFound());
        send(otherAdmin, put(cod), "{\"amount\":100}")
                .andExpect(status().isNotFound());

        // Cancelled shipments cannot carry COD.
        long cancelled = shipment(seed.admin(), "+14155561041");
        move(seed.admin(), cancelled, "CANCELLED").andExpect(status().isOk());
        send(seed.admin(), put("/api/v1/cod/shipments/" + cancelled),
                "{\"amount\":100}").andExpect(status().isBadRequest());

        long codId = id(send(seed.admin(), put(cod), "{\"amount\":100}"));
        // Handover before collection, and remit before handover, are rejected.
        send(seed.admin(), post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Cash has not been collected yet"));
        send(seed.admin(), post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"UTR-X\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Record the driver's cash handover first"));

        // Another company sees an empty ledger and 404s on this entry.
        send(otherAdmin, get("/api/v1/cod")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        send(otherAdmin, post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isNotFound());
        send(otherAdmin, post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"UTR-X\"}").andExpect(status().isNotFound());
        send(seed.admin(), post("/api/v1/cod/" + UNKNOWN + "/handover"))
                .andExpect(status().isNotFound());
        send(seed.admin(), post("/api/v1/cod/" + UNKNOWN + "/remit"),
                "{\"reference\":\"UTR-X\"}").andExpect(status().isNotFound());

        // A driver who is not assigned to the shipment cannot collect its COD,
        // and staff cannot use the driver-only cash-in-hand list.
        long unassigned = shipment(seed.admin(), "+14155561042");
        send(seed.admin(), put("/api/v1/cod/shipments/" + unassigned),
                "{\"amount\":75}").andExpect(status().isOk());
        send(seed.driver(), post("/api/v1/cod/shipments/" + unassigned + "/collect"))
                .andExpect(status().isNotFound());
        send(seed.driver(), post("/api/v1/cod/shipments/" + UNKNOWN + "/collect"))
                .andExpect(status().isNotFound());
        send(seed.admin(), get("/api/v1/cod/mine")).andExpect(status().isForbidden());
        send(seed.dispatcher(), get("/api/v1/cod/mine"))
                .andExpect(status().isForbidden());
        send(null, get("/api/v1/cod/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    void codMineShowsOnlyOwnUnhandedCash() throws Exception {
        Seed seed = seed("codmine", 13);
        Crew second = crew(seed.admin(), "codmine", "2", "+14155550113", "Sam");
        long secondShipment = shipment(seed.admin(), "+14155561051");
        assign(seed.admin(), secondShipment, second.driverId(), second.vehicleId());

        // Note: collect has no shipment-status check, so cash can be recorded
        // while a shipment is merely ASSIGNED (not out for delivery).
        long firstCod = id(send(seed.admin(),
                put("/api/v1/cod/shipments/" + seed.shipmentId()),
                "{\"amount\":100}"));
        long secondCod = id(send(seed.admin(),
                put("/api/v1/cod/shipments/" + secondShipment),
                "{\"amount\":200}"));
        send(seed.driver(), post("/api/v1/cod/shipments/" + seed.shipmentId()
                + "/collect")).andExpect(status().isOk());
        send(second.token(), post("/api/v1/cod/shipments/" + secondShipment
                + "/collect")).andExpect(status().isOk());

        JsonNode mine = body(send(seed.driver(), get("/api/v1/cod/mine")));
        assertEquals(1, mine.size());
        assertEquals(firstCod, mine.get(0).get("id").asLong());
        assertMoney(mine.get(0), "amount", 100);
        JsonNode theirs = body(send(second.token(), get("/api/v1/cod/mine")));
        assertEquals(1, theirs.size());
        assertEquals(secondCod, theirs.get(0).get("id").asLong());
        assertEquals("Sam Driver", theirs.get(0).get("driverName").asText());

        send(seed.admin(), post("/api/v1/cod/" + firstCod + "/handover"))
                .andExpect(status().isOk());
        send(seed.driver(), get("/api/v1/cod/mine"))
                .andExpect(jsonPath("$.length()").value(0));
        send(second.token(), get("/api/v1/cod/mine"))
                .andExpect(jsonPath("$.length()").value(1));
        send(seed.admin(), get("/api/v1/cod"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    // -------------------------------------------------------------- rate cards

    @Test
    void rateCardCrudValidationAndRoles() throws Exception {
        Seed seed = seed("ratecrud", 14);
        String otherAdmin = register("Ratecrud Other", "ratecrudother", 114);
        String card = """
                {"name":"Light","maxWeightKg":5,"baseCharge":50,"perKg":10,
                 "perKm":2,"active":true}""";

        send(seed.dispatcher(), post("/api/v1/rate-cards"), card)
                .andExpect(status().isForbidden());
        send(seed.driver(), post("/api/v1/rate-cards"), card)
                .andExpect(status().isForbidden());
        send(seed.driver(), get("/api/v1/rate-cards")).andExpect(status().isForbidden());
        send(null, get("/api/v1/rate-cards")).andExpect(status().isUnauthorized());

        JsonNode created = body(send(seed.admin(), post("/api/v1/rate-cards"), card)
                .andExpect(status().isCreated()));
        long cardId = created.get("id").asLong();
        assertEquals("Light", created.get("name").asText());
        assertEquals(true, created.get("active").asBoolean());
        assertMoney(created, "maxWeightKg", 5);
        assertMoney(created, "baseCharge", 50);
        assertMoney(created, "perKg", 10);
        assertMoney(created, "perKm", 2);

        String[] invalid = {
                "{\"name\":\"  \",\"baseCharge\":1,\"perKg\":1,\"perKm\":1}",
                "{\"name\":\"X\",\"baseCharge\":-1,\"perKg\":1,\"perKm\":1}",
                "{\"name\":\"X\",\"baseCharge\":1,\"perKm\":1}",
                "{\"name\":\"X\",\"baseCharge\":1,\"perKg\":1,\"perKm\":-0.5}",
                "{\"name\":\"X\",\"maxWeightKg\":0,\"baseCharge\":1,"
                        + "\"perKg\":1,\"perKm\":1}",
                "{\"name\":\"X\",\"maxWeightKg\":-3,\"baseCharge\":1,"
                        + "\"perKg\":1,\"perKm\":1}",
        };
        for (String payload : invalid) {
            send(seed.admin(), post("/api/v1/rate-cards"), payload)
                    .andExpect(status().isBadRequest());
        }

        send(seed.dispatcher(), get("/api/v1/rate-cards")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        send(otherAdmin, get("/api/v1/rate-cards")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String update = """
                {"name":"Light Plus","maxWeightKg":6,"baseCharge":60,"perKg":12,
                 "perKm":3,"active":true}""";
        send(seed.dispatcher(), put("/api/v1/rate-cards/" + cardId), update)
                .andExpect(status().isForbidden());
        send(otherAdmin, put("/api/v1/rate-cards/" + cardId), update)
                .andExpect(status().isNotFound());
        send(seed.admin(), put("/api/v1/rate-cards/" + UNKNOWN), update)
                .andExpect(status().isNotFound());
        JsonNode updated = body(send(seed.admin(),
                put("/api/v1/rate-cards/" + cardId), update)
                .andExpect(status().isOk()));
        assertEquals("Light Plus", updated.get("name").asText());
        assertMoney(updated, "baseCharge", 60);
        assertMoney(updated, "perKg", 12);

        // Omitting fields is rejected; explicit null maxWeightKg makes the
        // card an unbounded catch-all.
        send(seed.admin(), put("/api/v1/rate-cards/" + cardId),
                "{\"name\":\"Catch All\",\"baseCharge\":60,\"perKg\":12,\"perKm\":3}")
                .andExpect(status().isBadRequest());
        JsonNode catchAll = body(send(seed.admin(),
                put("/api/v1/rate-cards/" + cardId),
                "{\"name\":\"Catch All\",\"maxWeightKg\":null,\"baseCharge\":60,"
                        + "\"perKg\":12,\"perKm\":3,\"active\":false}")
                .andExpect(status().isOk()));
        assertTrue(catchAll.get("maxWeightKg").isNull());
        assertEquals(false, catchAll.get("active").asBoolean());
        send(seed.admin(), post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isBadRequest());

        send(seed.dispatcher(), delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isForbidden());
        send(otherAdmin, delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isNotFound());
        send(seed.admin(), delete("/api/v1/rate-cards/" + UNKNOWN))
                .andExpect(status().isNotFound());
        send(seed.admin(), delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isNoContent());
        send(seed.admin(), get("/api/v1/rate-cards"))
                .andExpect(jsonPath("$.length()").value(0));
        send(seed.admin(), delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isNotFound());
    }

    @Test
    void rateCardQuoteSlabSelectionBoundsRoundingAndNoMatch() throws Exception {
        Seed seed = seed("ratequote", 15);
        String otherAdmin = register("Ratequote Other", "ratequoteother", 115);

        // No cards at all for the other company yet.
        send(otherAdmin, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("No rate card covers this weight"));
        // An inactive card is never quoted.
        long otherCard = id(send(otherAdmin, post("/api/v1/rate-cards"), """
                {"name":"Only","maxWeightKg":5,"baseCharge":10,"perKg":1,"perKm":1,
                 "active":false}"""));
        send(otherAdmin, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isBadRequest());
        send(otherAdmin, put("/api/v1/rate-cards/" + otherCard), """
                {"name":"Only","maxWeightKg":5,"baseCharge":10,"perKg":1,"perKm":1,
                 "active":true}""").andExpect(status().isOk());
        // Above its only slab there is still no match; at the bound there is.
        send(otherAdmin, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":6,\"distanceKm\":0}").andExpect(status().isBadRequest());
        JsonNode otherQuote = body(send(otherAdmin, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":5,\"distanceKm\":0}").andExpect(status().isOk()));
        assertEquals("Only", otherQuote.get("rateCardName").asText());
        assertMoney(otherQuote, "charge", 15);

        // Slabs: small <=5kg, large <=20kg, unbounded catch-all, plus a cheap
        // inactive card that must never be quoted.
        rateCard(seed.admin(), "Small", "5", 50, 10, 2, true);
        rateCard(seed.admin(), "Large", "20", 80, 8, 3, true);
        rateCard(seed.admin(), "CatchAll", null, 200, 5, 1, true);
        rateCard(seed.admin(), "Inactive Cheap", "100", 1, 0, 0, false);
        send(seed.admin(), get("/api/v1/rate-cards"))
                .andExpect(jsonPath("$.length()").value(4));

        // Exact upper bound stays in the slab: 50 + 10*5 + 2*10 = 120.
        assertQuote(seed.admin(), "5", "10", "Small", 120);
        // Just over the bound moves up: 80 + 8*5.01 + 0 = 120.08.
        assertQuote(seed.admin(), "5.01", "0", "Large", 120.08);
        // Exact large bound beats the catch-all: 80 + 8*20 + 3*10 = 270.
        assertQuote(seed.admin(), "20", "10", "Large", 270);
        // Over every bounded slab: 200 + 5*25 + 1*10 = 335.
        assertQuote(seed.dispatcher(), "25", "10", "CatchAll", 335);
        // Minimum weight, zero distance: 50 + 10*0.01 = 50.10.
        assertQuote(seed.admin(), "0.01", "0", "Small", 50.10);
        // Charge rounding HALF_UP: 50 + 10*1.005 + 2*0.333 = 60.716 -> 60.72.
        assertQuote(seed.admin(), "1.005", "0.333", "Small", 60.72);

        for (String payload : new String[] {
                "{\"weightKg\":0,\"distanceKm\":1}",
                "{\"weightKg\":-1,\"distanceKm\":1}",
                "{\"weightKg\":1,\"distanceKm\":-1}",
                "{\"distanceKm\":1}",
                "{\"weightKg\":1}"}) {
            send(seed.admin(), post("/api/v1/rate-cards/quote"), payload)
                    .andExpect(status().isBadRequest());
        }
        send(seed.driver(), post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isForbidden());
        send(null, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isUnauthorized());

        // A cheaper card in the same slab does not win: selection is by
        // smallest covering slab (earliest card on a tie), not by price.
        rateCard(seed.admin(), "Small Cheap", "5", 1, 0, 0, true);
        assertQuote(seed.admin(), "5", "10", "Small", 120);
    }

    // ------------------------------------------------------------ auth matrix

    @Test
    void unauthenticatedAndWrongRoleMatrixAcrossInvoiceAndOps() throws Exception {
        Seed seed = seed("authmatrix", 16);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long invoiceId = id(send(seed.admin(), post("/api/v1/invoices"), """
                {"shipmentId":%d,"invoiceDate":"%s","amount":100}"""
                .formatted(seed.shipmentId(), today)));
        long codId = id(send(seed.admin(),
                put("/api/v1/cod/shipments/" + seed.shipmentId()),
                "{\"amount\":100}"));
        long cardId = rateCard(seed.admin(), "Matrix", "5", 10, 1, 1, true);
        String invoice = "/api/v1/invoices/" + invoiceId;
        String invoiceJson = ("{\"shipmentId\":%d,\"invoiceDate\":\"%s\","
                + "\"amount\":100}").formatted(seed.shipmentId(), today);
        String paymentJson = ("{\"amount\":1,\"paymentDate\":\"%s\","
                + "\"paymentMethod\":\"CASH\"}").formatted(today.minusDays(1));
        String cardJson = "{\"name\":\"Matrix\",\"maxWeightKg\":5,"
                + "\"baseCharge\":10,\"perKg\":1,\"perKm\":1,\"active\":true}";

        // Every endpoint rejects anonymous callers with 401.
        send(null, get("/api/v1/invoices")).andExpect(status().isUnauthorized());
        send(null, get(invoice)).andExpect(status().isUnauthorized());
        send(null, get(invoice + "/pdf")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/invoices"), invoiceJson)
                .andExpect(status().isUnauthorized());
        send(null, patch(invoice + "/payment-status"), "{\"status\":\"PAID\"}")
                .andExpect(status().isUnauthorized());
        send(null, post(invoice + "/payments"), paymentJson)
                .andExpect(status().isUnauthorized());
        send(null, get(invoice + "/payments")).andExpect(status().isUnauthorized());
        send(null, get(invoice + "/history")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/shipments/" + seed.shipmentId() + "/failed-attempt"),
                "{\"reason\":\"NOT_HOME\"}").andExpect(status().isUnauthorized());
        send(null, get("/api/v1/ndr")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/ndr/1/resolve"), "{}")
                .andExpect(status().isUnauthorized());
        send(null, put("/api/v1/cod/shipments/" + seed.shipmentId()),
                "{\"amount\":1}").andExpect(status().isUnauthorized());
        send(null, post("/api/v1/cod/shipments/" + seed.shipmentId() + "/collect"))
                .andExpect(status().isUnauthorized());
        send(null, get("/api/v1/cod")).andExpect(status().isUnauthorized());
        send(null, get("/api/v1/cod/mine")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"X\"}").andExpect(status().isUnauthorized());
        send(null, get("/api/v1/rate-cards")).andExpect(status().isUnauthorized());
        send(null, post("/api/v1/rate-cards"), cardJson)
                .andExpect(status().isUnauthorized());
        send(null, put("/api/v1/rate-cards/" + cardId), cardJson)
                .andExpect(status().isUnauthorized());
        send(null, delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isUnauthorized());
        send(null, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isUnauthorized());

        // A driver is barred from every staff/admin endpoint.
        String driver = seed.driver();
        send(driver, get("/api/v1/invoices")).andExpect(status().isForbidden());
        send(driver, get(invoice)).andExpect(status().isForbidden());
        send(driver, get(invoice + "/pdf")).andExpect(status().isForbidden());
        send(driver, post("/api/v1/invoices"), invoiceJson)
                .andExpect(status().isForbidden());
        send(driver, patch(invoice + "/payment-status"), "{\"status\":\"PAID\"}")
                .andExpect(status().isForbidden());
        send(driver, post(invoice + "/payments"), paymentJson)
                .andExpect(status().isForbidden());
        send(driver, get(invoice + "/payments")).andExpect(status().isForbidden());
        send(driver, get(invoice + "/history")).andExpect(status().isForbidden());
        send(driver, get("/api/v1/ndr")).andExpect(status().isForbidden());
        send(driver, post("/api/v1/ndr/1/resolve"), "{}")
                .andExpect(status().isForbidden());
        send(driver, put("/api/v1/cod/shipments/" + seed.shipmentId()),
                "{\"amount\":1}").andExpect(status().isForbidden());
        send(driver, get("/api/v1/cod")).andExpect(status().isForbidden());
        send(driver, post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isForbidden());
        send(driver, post("/api/v1/cod/" + codId + "/remit"),
                "{\"reference\":\"X\"}").andExpect(status().isForbidden());
        send(driver, get("/api/v1/rate-cards")).andExpect(status().isForbidden());
        send(driver, post("/api/v1/rate-cards"), cardJson)
                .andExpect(status().isForbidden());
        send(driver, put("/api/v1/rate-cards/" + cardId), cardJson)
                .andExpect(status().isForbidden());
        send(driver, delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isForbidden());
        send(driver, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":1,\"distanceKm\":1}").andExpect(status().isForbidden());

        // Staff are barred from the three driver-only endpoints.
        for (String staff : new String[] {seed.admin(), seed.dispatcher()}) {
            send(staff, post("/api/v1/shipments/" + seed.shipmentId()
                    + "/failed-attempt"), "{\"reason\":\"NOT_HOME\"}")
                    .andExpect(status().isForbidden());
            send(staff, post("/api/v1/cod/shipments/" + seed.shipmentId()
                    + "/collect")).andExpect(status().isForbidden());
            send(staff, get("/api/v1/cod/mine")).andExpect(status().isForbidden());
        }

        // A dispatcher is barred from the admin-only writes.
        String dispatcher = seed.dispatcher();
        send(dispatcher, post("/api/v1/invoices"), invoiceJson)
                .andExpect(status().isForbidden());
        send(dispatcher, patch(invoice + "/payment-status"),
                "{\"status\":\"PAID\"}").andExpect(status().isForbidden());
        send(dispatcher, post(invoice + "/payments"), paymentJson)
                .andExpect(status().isForbidden());
        send(dispatcher, post("/api/v1/rate-cards"), cardJson)
                .andExpect(status().isForbidden());
        send(dispatcher, put("/api/v1/rate-cards/" + cardId), cardJson)
                .andExpect(status().isForbidden());
        send(dispatcher, delete("/api/v1/rate-cards/" + cardId))
                .andExpect(status().isForbidden());
    }


    @Test
    void concurrentNdrResolveExactlyOneWins() throws Exception {
        Seed seed = seed("ndrrace", 21);
        outForDelivery(seed);
        long attemptId = body(send(seed.driver(),
                post("/api/v1/shipments/" + seed.shipmentId() + "/failed-attempt"),
                "{\"reason\":\"NOT_HOME\"}").andExpect(status().isCreated()))
                .get("id").asLong();
        String resolve = "/api/v1/ndr/" + attemptId + "/resolve";
        // The attempt row lock serialises concurrent resolves.
        List<Integer> statuses = concurrentStatuses(
                () -> send(seed.admin(), post(resolve), "{\"note\":\"first\"}")
                        .andReturn().getResponse().getStatus(),
                () -> send(seed.dispatcher(), post(resolve), "{\"note\":\"second\"}")
                        .andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 409), statuses.stream().sorted().toList());
        send(seed.admin(), get("/api/v1/ndr")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void concurrentCodRemitExactlyOneWins() throws Exception {
        Seed seed = seed("codrace", 22);
        outForDelivery(seed);
        String cod = "/api/v1/cod/shipments/" + seed.shipmentId();
        long codId = body(send(seed.admin(), put(cod), "{\"amount\":100}")
                .andExpect(status().isOk())).get("id").asLong();
        send(seed.driver(), post(cod + "/collect")).andExpect(status().isOk());
        send(seed.dispatcher(), post("/api/v1/cod/" + codId + "/handover"))
                .andExpect(status().isOk());
        String remit = "/api/v1/cod/" + codId + "/remit";
        // The COD row lock serialises concurrent remits; the loser's
        // reference must not overwrite the winner's.
        List<Integer> statuses = concurrentStatuses(
                () -> send(seed.admin(), post(remit), "{\"reference\":\"UTR-A\"}")
                        .andReturn().getResponse().getStatus(),
                () -> send(seed.dispatcher(), post(remit), "{\"reference\":\"UTR-B\"}")
                        .andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 409), statuses.stream().sorted().toList());
        JsonNode after = body(send(seed.admin(), get("/api/v1/cod"))
                .andExpect(status().isOk()));
        assertEquals("REMITTED", after.get(0).get("status").asText());
        String ref = after.get(0).get("remittanceRef").asText();
        assertTrue(ref.equals("UTR-A") || ref.equals("UTR-B"));
    }

    /** Runs both calls from a common start gate and returns their statuses. */
    private List<Integer> concurrentStatuses(Callable<Integer> first,
                                             Callable<Integer> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<Integer> a = pool.submit(() -> { start.await(); return first.call(); });
            Future<Integer> b = pool.submit(() -> { start.await(); return second.call(); });
            start.countDown();
            return List.of(a.get(60, TimeUnit.SECONDS), b.get(60, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    // ----------------------------------------------------------------- helpers

    private record Seed(String admin, String dispatcher, String driver,
                        long driverId, long vehicleId, long shipmentId) {}

    private record Crew(String token, long driverId, long vehicleId) {}

    /** Company + dispatcher + driver/vehicle/user + assigned shipment. */
    private Seed seed(String slug, int seq) throws Exception {
        String admin = register(slug, slug, seq);
        send(admin, post("/api/v1/users"), """
                {"firstName":"Sam","lastName":"Dispatcher",
                 "email":"dispatcher@%s.test","password":"password123",
                 "role":"DISPATCHER"}""".formatted(slug))
                .andExpect(status().isCreated());
        Crew crew = crew(admin, slug, "", "+1415555%04d".formatted(seq), "Dee");
        long shipmentId = shipment(admin, "+1415556%04d".formatted(seq));
        assign(admin, shipmentId, crew.driverId(), crew.vehicleId());
        return new Seed(admin, jwtService.generateToken("dispatcher@" + slug + ".test"),
                crew.token(), crew.driverId(), crew.vehicleId(), shipmentId);
    }

    private Crew crew(String admin, String slug, String suffix, String phone,
                      String firstName) throws Exception {
        String nextYear = LocalDate.now().plusYears(1).toString();
        long driverId = id(send(admin, post("/api/v1/drivers"), """
                {"driverCode":"D%s","firstName":"%s","lastName":"Driver",
                 "phoneNumber":"%s","licenseNumber":"L%s",
                 "licenseExpiryDate":"%s"}"""
                .formatted(suffix, firstName, phone, suffix, nextYear)));
        long vehicleId = id(send(admin, post("/api/v1/vehicles"), """
                {"vehicleNumber":"V%s","vehicleType":"Truck","capacity":1000,
                 "registrationNumber":"R%s","insuranceExpiryDate":"%s"}"""
                .formatted(suffix, suffix, nextYear)));
        String email = "driver" + suffix + "@" + slug + ".test";
        send(admin, post("/api/v1/users"), """
                {"firstName":"%s","lastName":"Driver","email":"%s",
                 "password":"password123","role":"DRIVER","driverId":%d}"""
                .formatted(firstName, email, driverId))
                .andExpect(status().isCreated());
        return new Crew(jwtService.generateToken(email), driverId, vehicleId);
    }

    private String register(String name, String slug, int seq) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content("""
                                {"companyName":"%s","companyEmail":"office@%s.test",
                                 "companyPhone":"+1415557%04d","address":"Main Road",
                                 "firstName":"Ada","lastName":"Admin",
                                 "email":"admin@%s.test","password":"password123"}"""
                                .formatted(name, slug, seq, slug)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private long shipment(String admin, String customerPhone) throws Exception {
        return id(send(admin, post("/api/v1/shipments"), """
                {"customerName":"Jane","customerPhone":"%s",
                 "pickupAddress":"10 Pickup Road",
                 "deliveryAddress":"25 Delivery Avenue","weight":10}"""
                .formatted(customerPhone)));
    }

    private void assign(String admin, long shipmentId, long driverId, long vehicleId)
            throws Exception {
        send(admin, post("/api/v1/shipments/" + shipmentId + "/assignment"),
                "{\"driverId\":%d,\"vehicleId\":%d}".formatted(driverId, vehicleId))
                .andExpect(status().isOk());
    }

    private void outForDelivery(Seed seed) throws Exception {
        for (String next : new String[] {
                "ACCEPTED", "PICKED_UP", "IN_TRANSIT", "OUT_FOR_DELIVERY"}) {
            move(seed.driver(), seed.shipmentId(), next).andExpect(status().isOk());
        }
    }

    private long rateCard(String admin, String name, String maxWeightKg,
                          int baseCharge, int perKg, int perKm, boolean active)
            throws Exception {
        String max = maxWeightKg == null ? "" : "\"maxWeightKg\":" + maxWeightKg + ",";
        return id(send(admin, post("/api/v1/rate-cards"),
                ("{\"name\":\"%s\",%s\"baseCharge\":%d,\"perKg\":%d,\"perKm\":%d,"
                        + "\"active\":%s}")
                        .formatted(name, max, baseCharge, perKg, perKm, active)));
    }

    private void assertQuote(String token, String weightKg, String distanceKm,
                             String cardName, double charge) throws Exception {
        JsonNode quote = body(send(token, post("/api/v1/rate-cards/quote"),
                "{\"weightKg\":%s,\"distanceKm\":%s}".formatted(weightKg, distanceKm))
                .andExpect(status().isOk()));
        assertEquals(cardName, quote.get("rateCardName").asText());
        assertTrue(quote.get("rateCardId").asLong() > 0);
        assertMoney(quote, "charge", charge);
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

    private ResultActions move(String token, long shipmentId, String next)
            throws Exception {
        return send(token, patch("/api/v1/shipments/" + shipmentId + "/status"),
                "{\"status\":\"%s\"}".formatted(next));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long id(ResultActions result) throws Exception {
        return body(result.andExpect(status().is2xxSuccessful())).get("id").asLong();
    }

    private void assertMoney(JsonNode node, String field, double expected) {
        assertEquals(expected, node.get(field).asDouble(), 0.001,
                field + " in " + node);
    }
}
