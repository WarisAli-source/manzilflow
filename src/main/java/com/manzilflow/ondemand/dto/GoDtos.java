package com.manzilflow.ondemand.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ondemand.entity.GoFareRule;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

public final class GoDtos {

    private GoDtos() {}

    public record QuoteRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal pickupLat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal pickupLng,
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal dropLat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal dropLng,
            @Size(max = 5) List<@Valid StopRequest> stops) {}

    public record StopRequest(@NotBlank @Size(max = 300) String address,
                              @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
                              @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {}
    public record StopResponse(String address, BigDecimal latitude, BigDecimal longitude) {}

    public record QuoteLine(String vehicleType, BigDecimal distanceKm, BigDecimal fare, BigDecimal surge) {}

    public record CreateOrderRequest(
            @NotBlank @Size(max = 20) String vehicleType,
            @NotBlank @Size(max = 300) String pickupAddress,
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal pickupLat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal pickupLng,
            @NotBlank @Size(max = 300) String dropAddress,
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal dropLat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal dropLng,
            @Size(max = 300) String itemDescription,
            @NotBlank @Size(max = 100) String receiverName,
            @NotBlank @Size(max = 20) String receiverPhone,
            @Size(max = 30) String promoCode,
            Instant scheduledFor,
            @Size(max = 5) List<@Valid StopRequest> stops) {}

    public record CancelRequest(@Size(max = 200) String reason) {}

    public record RatingRequest(@NotNull @Min(1) @Max(5) Integer rating) {}

    public record AssignRequest(@NotNull Long driverId) {}

    public record DeliverRequest(@NotBlank @Size(min = 6, max = 6) String code) {}

    public record LocationRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {}

    public record FareRequest(
            @NotNull @DecimalMin("0") BigDecimal baseFare,
            @NotNull @DecimalMin("0") BigDecimal perKm,
            @NotNull @DecimalMin("0") BigDecimal minFare,
            @DecimalMin("0") @jakarta.validation.constraints.DecimalMax("50") BigDecimal commissionPct) {}

    public record FareResponse(String vehicleType, BigDecimal baseFare, BigDecimal perKm,
                               BigDecimal minFare, BigDecimal commissionPct) {
        public static FareResponse from(GoFareRule rule) {
            return new FareResponse(rule.getVehicleType(), rule.getBaseFare(), rule.getPerKm(),
                    rule.getMinFare(), rule.getCommissionPct());
        }
    }

    /**
     * Driver choices for the platform assign dialog. {@code online} is the
     * driver's Go board toggle (offline drivers can still be assigned by
     * the super admin), {@code busy} means they already hold an active Go
     * job, and {@code vehicleType} is their Go vehicle type ({@code null}
     * for company drivers who have not set one).
     */
    public record DriverOption(Long id, String name, String phoneNumber, String company,
                               boolean online, boolean busy, String vehicleType,
                               BigDecimal latitude, BigDecimal longitude, Instant locationAt) {
        public static DriverOption from(Driver driver, boolean busy) {
            return new DriverOption(driver.getId(),
                    driver.getFirstName() + " " + driver.getLastName(), driver.getPhoneNumber(),
                    driver.getCompany().getName(), driver.isGoOnline(), busy,
                    driver.getGoVehicleType(), driver.getGoLat(), driver.getGoLng(), driver.getGoLocationAt());
        }
    }

    public record OrderResponse(
            Long id, GoStatus status, String vehicleType,
            String pickupAddress, BigDecimal pickupLat, BigDecimal pickupLng,
            String dropAddress, BigDecimal dropLat, BigDecimal dropLng,
            List<StopResponse> stops,
            String itemDescription, String receiverName, String receiverPhone,
            BigDecimal distanceKm, BigDecimal fare, String paymentMode,
            String deliveryCode, String customerPhone,
            Long driverId, String driverName, String driverPhone,
            BigDecimal driverLat, BigDecimal driverLng, Instant driverLocationAt,
            Instant createdAt, Instant assignedAt, Instant pickedUpAt, Instant deliveredAt,
            String cancelReason, Integer rating,
            String vehicleNumber, Double driverRating, Integer driverRatingCount, Integer customerRating,
            Instant scheduledFor, BigDecimal discount) {

        public OrderResponse withDriverRating(Double average, int count) {
            return new OrderResponse(id, status, vehicleType, pickupAddress, pickupLat, pickupLng, dropAddress, dropLat, dropLng,
                    stops, itemDescription, receiverName, receiverPhone, distanceKm, fare, paymentMode, deliveryCode, customerPhone,
                    driverId, driverName, driverPhone, driverLat, driverLng, driverLocationAt, createdAt, assignedAt, pickedUpAt, deliveredAt,
                    cancelReason, rating, vehicleNumber, average, count, customerRating, scheduledFor, discount);
        }

        /** The delivery code is shown only to the customer who owns the order. */
        public static OrderResponse from(GoOrder o, boolean includeCode) {
            Driver d = o.getDriver();
            return new OrderResponse(o.getId(), o.getStatus(), o.getVehicleType(),
                    o.getPickupAddress(), o.getPickupLat(), o.getPickupLng(),
                    o.getDropAddress(), o.getDropLat(), o.getDropLng(),
                    o.getStops().stream().map(stop -> new StopResponse(stop.getAddress(), stop.getLatitude(), stop.getLongitude())).toList(),
                    o.getItemDescription(), o.getReceiverName(), o.getReceiverPhone(),
                    o.getDistanceKm(), o.getFare(), o.getPaymentMode(),
                    includeCode ? o.getDeliveryCode() : null, o.getCustomer().getPhoneNumber(),
                    d == null ? null : d.getId(),
                    d == null ? null : d.getFirstName() + " " + d.getLastName(),
                    d == null ? null : d.getPhoneNumber(),
                    o.getDriverLat(), o.getDriverLng(), o.getDriverLocationAt(),
                    o.getCreatedAt(), o.getAssignedAt(), o.getPickedUpAt(), o.getDeliveredAt(),
                    o.getCancelReason(), o.getRating(),
                    d == null ? null : d.getVehicleNumber(), null, null, o.getCustomerRating(),
                    o.getScheduledFor(), o.getDiscount());
        }
    }

    public record SettlementRow(Long id, BigDecimal amount, String reference, String note, Instant createdAt) {}

    public record DriverEarnings(BigDecimal today, BigDecimal week, BigDecimal month, BigDecimal total,
                                 int trips, Double averageRating, int ratings, java.util.List<OrderResponse> recent,
                                 BigDecimal commission, BigDecimal net, BigDecimal settled, BigDecimal due,
                                 java.util.List<SettlementRow> settlements) {}

    public record OnlineRequest(boolean online, BigDecimal latitude, BigDecimal longitude) {}

    public record AvailableJob(
            Long id, String vehicleType, String pickupAddress, BigDecimal pickupLat, BigDecimal pickupLng,
            String dropAddress, BigDecimal dropLat, BigDecimal dropLng, String itemDescription,
            BigDecimal distanceKm, BigDecimal fare, BigDecimal youEarn, BigDecimal pickupDistanceKm,
            String paymentMode, Instant createdAt) {}

    public record DriverProfile(
            Long id, String name, String phone, String email, String vehicleType, String vehicleNumber,
            boolean independent, boolean online, Double rating, int ratingCount, int trips) {}

    public record VehicleRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 20) String vehicleType,
            @jakarta.validation.constraints.Size(max = 20) String vehicleNumber) {}
}
