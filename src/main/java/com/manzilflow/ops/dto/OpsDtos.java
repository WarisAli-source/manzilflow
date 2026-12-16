package com.manzilflow.ops.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.ops.entity.CodEntry;
import com.manzilflow.ops.entity.DeliveryAttempt;
import com.manzilflow.ops.entity.NdrReason;
import com.manzilflow.ops.entity.RateCard;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class OpsDtos {

    private OpsDtos() {}

    public record FailedAttemptRequest(@NotNull NdrReason reason, @Size(max = 500) String note,
                                       LocalDate reattemptOn) {}

    public record ResolveRequest(@Size(max = 500) String note, LocalDate reattemptOn) {}

    public record AttemptResponse(Long id, Long shipmentId, String shipmentNumber, String customerName,
                                  String customerPhone, String deliveryAddress, String driverName,
                                  NdrReason reason, String note, Instant attemptedAt,
                                  LocalDate reattemptOn, long attemptCount, boolean returnRecommended,
                                  boolean resolved, String resolutionNote) {
        public static AttemptResponse from(DeliveryAttempt a, long count) {
            var s = a.getShipment();
            var d = a.getDriver();
            return new AttemptResponse(a.getId(), s.getId(), s.getShipmentNumber(), s.getCustomerName(),
                    s.getCustomerPhone(), s.getDeliveryAddress(),
                    d == null ? null : d.getFirstName() + " " + d.getLastName(), a.getReason(),
                    a.getNote(), a.getAttemptedAt(), a.getReattemptOn(), count, count >= 3,
                    a.isResolved(), a.getResolutionNote());
        }
    }

    public record CodRequest(@NotNull @DecimalMin("0.01") BigDecimal amount) {}

    public record RemitRequest(@NotBlank @Size(max = 100) String reference) {}

    public record CodResponse(Long id, Long shipmentId, String shipmentNumber, BigDecimal amount,
                              String driverName, Instant collectedAt, Instant handedOverAt,
                              Instant remittedAt, String remittanceRef, String status) {
        public static CodResponse from(CodEntry e) {
            var d = e.getDriver();
            String status = e.getRemittedAt() != null ? "REMITTED"
                    : e.getHandedOverAt() != null ? "HANDED_OVER"
                    : e.getCollectedAt() != null ? "COLLECTED" : "TO_COLLECT";
            return new CodResponse(e.getId(), e.getShipment().getId(), e.getShipment().getShipmentNumber(),
                    e.getAmount(), d == null ? null : d.getFirstName() + " " + d.getLastName(),
                    e.getCollectedAt(), e.getHandedOverAt(), e.getRemittedAt(), e.getRemittanceRef(), status);
        }
    }

    public record RateCardRequest(@NotBlank @Size(max = 100) String name,
                                  @DecimalMin("0.01") BigDecimal maxWeightKg,
                                  @NotNull @DecimalMin("0") BigDecimal baseCharge,
                                  @NotNull @DecimalMin("0") BigDecimal perKg,
                                  @NotNull @DecimalMin("0") BigDecimal perKm,
                                  boolean active) {}

    public record RateCardResponse(Long id, String name, BigDecimal maxWeightKg, BigDecimal baseCharge,
                                   BigDecimal perKg, BigDecimal perKm, boolean active) {
        public static RateCardResponse from(RateCard c) {
            return new RateCardResponse(c.getId(), c.getName(), c.getMaxWeightKg(), c.getBaseCharge(),
                    c.getPerKg(), c.getPerKm(), c.isActive());
        }
    }

    public record QuoteRequest(@NotNull @DecimalMin("0.01") BigDecimal weightKg,
                               @NotNull @DecimalMin("0") BigDecimal distanceKm) {}

    public record QuoteResponse(Long rateCardId, String rateCardName, BigDecimal charge) {}
}
