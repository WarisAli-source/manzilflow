package com.manzilflow.growth.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import jakarta.validation.Validator;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.dto.request.DriverRequest;
import com.manzilflow.driver.repository.DriverRepository;
import com.manzilflow.driver.service.DriverService;
import com.manzilflow.invoice.repository.InvoiceRepository;
import com.manzilflow.shipment.repository.ShipmentRepository;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.vehicle.dto.request.VehicleRequest;
import com.manzilflow.vehicle.repository.VehicleRepository;
import com.manzilflow.vehicle.service.VehicleService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** CSV files open directly in Excel and Google Sheets. */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER')")
public class ExportImportController {

    public record ImportResult(int imported, List<String> errors) {}

    private final UserRepository users;
    private final ShipmentRepository shipments;
    private final DriverRepository drivers;
    private final VehicleRepository vehicles;
    private final InvoiceRepository invoices;
    private final DriverService driverService;
    private final VehicleService vehicleService;
    private final Validator validator;

    public ExportImportController(UserRepository users, ShipmentRepository shipments,
                                  DriverRepository drivers, VehicleRepository vehicles,
                                  InvoiceRepository invoices, DriverService driverService,
                                  VehicleService vehicleService, Validator validator) {
        this.users = users;
        this.shipments = shipments;
        this.drivers = drivers;
        this.vehicles = vehicles;
        this.invoices = invoices;
        this.driverService = driverService;
        this.vehicleService = vehicleService;
        this.validator = validator;
    }

    @GetMapping("/export/{kind}")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ResponseEntity<byte[]> export(Authentication auth, @PathVariable String kind) {
        Company company = users.findByEmailIgnoreCase(auth.getName()).orElseThrow().getCompany();
        StringBuilder csv = new StringBuilder("\uFEFF");
        switch (kind) {
            case "shipments" -> {
                row(csv, "Shipment", "Status", "Customer", "Phone", "Pickup", "Delivery",
                        "Weight", "Driver", "Vehicle", "Created");
                shipments.findAllByCompanyOrderByCreatedAtDesc(company).forEach(s -> row(csv,
                        s.getShipmentNumber(), s.getStatus(), s.getCustomerName(),
                        s.getCustomerPhone(), s.getPickupAddress(), s.getDeliveryAddress(),
                        s.getWeight(),
                        s.getAssignedDriver() == null ? "" : s.getAssignedDriver().getFirstName()
                                + " " + s.getAssignedDriver().getLastName(),
                        s.getAssignedVehicle() == null ? "" : s.getAssignedVehicle().getVehicleNumber(),
                        s.getCreatedAt()));
            }
            case "drivers" -> {
                row(csv, "Code", "First name", "Last name", "Phone", "Licence", "Licence expiry",
                        "Active");
                drivers.findAllByCompany(company).forEach(d -> row(csv, d.getDriverCode(),
                        d.getFirstName(), d.getLastName(), d.getPhoneNumber(),
                        d.getLicenseNumber(), d.getLicenseExpiryDate(), d.isActive()));
            }
            case "vehicles" -> {
                row(csv, "Number", "Type", "Capacity", "Registration", "Insurance expiry",
                        "Active");
                vehicles.findAllByCompany(company).forEach(v -> row(csv, v.getVehicleNumber(),
                        v.getVehicleType(), v.getCapacity(), v.getRegistrationNumber(),
                        v.getInsuranceExpiryDate(), v.isActive()));
            }
            case "invoices" -> {
                row(csv, "Invoice", "Shipment", "Date", "Due", "Currency", "Amount", "Tax",
                        "Total", "Status");
                invoices.findAllByCompanyOrderByCreatedAtDesc(company).forEach(i -> row(csv,
                        i.getInvoiceNumber(), i.getShipment().getShipmentNumber(),
                        i.getInvoiceDate(), i.getDueDate(), i.getCurrencyCode(), i.getAmount(),
                        i.getTax(), i.getTotalAmount(), i.getPaymentStatus()));
            }
            default -> throw new IllegalArgumentException("Unknown export");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + kind + ".csv\"")
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Columns: code, first name, last name, phone, licence number, licence expiry (yyyy-mm-dd). */
    @PostMapping("/import/drivers")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ImportResult importDrivers(Authentication auth, @RequestParam("file") MultipartFile file)
            throws IOException {
        return load(file, 6, cells -> driverService.create(auth, validated(new DriverRequest(
                cells.get(0), cells.get(1), cells.get(2), cells.get(3), cells.get(4),
                LocalDate.parse(cells.get(5))))));
    }

    /** Columns: number, type, capacity, registration, insurance expiry (yyyy-mm-dd). */
    @PostMapping("/import/vehicles")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ImportResult importVehicles(Authentication auth,
                                       @RequestParam("file") MultipartFile file)
            throws IOException {
        return load(file, 5, cells -> vehicleService.create(auth, validated(new VehicleRequest(
                cells.get(0), cells.get(1), new BigDecimal(cells.get(2)), cells.get(3),
                LocalDate.parse(cells.get(4))))));
    }

    /** Same bean validation the @Valid create endpoints apply; load() turns
     *  a failure into a per-row import error. */
    private <T> T validated(T request) {
        var violations = validator.validate(request);
        if (!violations.isEmpty()) {
            var first = violations.stream()
                    .min(Comparator.comparing(v -> v.getPropertyPath().toString()))
                    .orElseThrow();
            throw new IllegalArgumentException(
                    first.getPropertyPath() + ": " + first.getMessage());
        }
        return request;
    }

    private ImportResult load(MultipartFile file, int columns,
                              java.util.function.Consumer<List<String>> create) throws IOException {
        if (file.isEmpty() || file.getSize() > 1_000_000) {
            throw new IllegalArgumentException("Upload a CSV file under 1 MB");
        }
        String[] lines = new String(file.getBytes(), StandardCharsets.UTF_8)
                .replace("\uFEFF", "").split("\\r?\\n");
        if (lines.length > 501) {
            throw new IllegalArgumentException("Import at most 500 rows at a time");
        }
        int imported = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            List<String> cells = split(lines[i]);
            try {
                if (cells.size() < columns || cells.subList(0, columns).stream().anyMatch(String::isBlank)) {
                    throw new IllegalArgumentException("expected " + columns + " filled columns");
                }
                create.accept(cells);
                imported++;
            } catch (RuntimeException exception) {
                errors.add("Row " + (i + 1) + ": " + exception.getMessage());
            }
        }
        return new ImportResult(imported, errors);
    }

    private static List<String> split(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (char c : line.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                cells.add(cell.toString().trim());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString().trim());
        return cells;
    }

    private static void row(StringBuilder csv, Object... values) {
        for (int i = 0; i < values.length; i++) {
            String text = values[i] == null ? "" : values[i].toString();
            // A leading = + - @ would run as a formula in Excel, in any column.
            String stripped = text.stripLeading();
            if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) {
                text = "'" + text;
            }
            csv.append(i == 0 ? "" : ",").append('"').append(text.replace("\"", "\"\"")).append('"');
        }
        csv.append('\n');
    }
}
