package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.ondemand.entity.GoPromoCode;
import com.manzilflow.ondemand.repository.GoPromoCodeRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoPromoService {

    public record PromoRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9]{3,30}") String code,
                               @Min(1) @Max(100) int percentOff, @NotNull BigDecimal maxDiscount,
                               Instant expiresAt, Integer usesLeft) {}

    public record PromoResponse(Long id, String code, int percentOff, BigDecimal maxDiscount, boolean active,
                                Instant expiresAt, Integer usesLeft) {
        static PromoResponse from(GoPromoCode p) {
            return new PromoResponse(p.getId(), p.getCode(), p.getPercentOff(), p.getMaxDiscount(), p.isActive(),
                    p.getExpiresAt(), p.getUsesLeft());
        }
    }

    private final GoPromoCodeRepository promos;

    public GoPromoService(GoPromoCodeRepository promos) {
        this.promos = promos;
    }

    /** Checks a code without using it, for the booking screen. */
    @Transactional(readOnly = true)
    public PromoResponse check(String code) {
        GoPromoCode promo = promos.findByCode(code.trim()).orElseThrow(() -> new IllegalArgumentException("Promo code not found"));
        requireUsable(promo);
        return PromoResponse.from(promo);
    }

    /** Validates and uses one redemption; returns the discount for this fare. Call inside the order transaction. */
    @Transactional
    public BigDecimal redeem(String code, BigDecimal fare) {
        GoPromoCode promo = promos.findByCodeForUpdate(code.trim()).orElseThrow(() -> new IllegalArgumentException("Promo code not found"));
        requireUsable(promo);
        if (promo.getUsesLeft() != null) promo.setUsesLeft(promo.getUsesLeft() - 1);
        BigDecimal off = fare.multiply(BigDecimal.valueOf(promo.getPercentOff())).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal discount = off.min(promo.getMaxDiscount());
        // never discount the whole fare: keep at least Rs 1 payable
        return discount.min(fare.subtract(BigDecimal.ONE).max(BigDecimal.ZERO));
    }

    private void requireUsable(GoPromoCode promo) {
        if (!promo.isActive()) throw new IllegalArgumentException("This promo code is not active");
        if (promo.getExpiresAt() != null && promo.getExpiresAt().isBefore(Instant.now())) throw new IllegalArgumentException("This promo code has expired");
        if (promo.getUsesLeft() != null && promo.getUsesLeft() <= 0) throw new IllegalArgumentException("This promo code has been fully used");
    }

    @Transactional(readOnly = true)
    public List<PromoResponse> list() {
        return promos.findAll().stream().map(PromoResponse::from).toList();
    }

    @Transactional
    public PromoResponse create(PromoRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (promos.existsByCodeIgnoreCase(code)) throw new DataConflictException("That promo code already exists");
        if (request.maxDiscount().signum() <= 0) throw new IllegalArgumentException("Max discount must be above zero");
        GoPromoCode promo = new GoPromoCode();
        promo.setCode(code);
        promo.setPercentOff(request.percentOff());
        promo.setMaxDiscount(request.maxDiscount());
        promo.setExpiresAt(request.expiresAt());
        promo.setUsesLeft(request.usesLeft());
        return PromoResponse.from(promos.save(promo));
    }

    @Transactional
    public PromoResponse setActive(Long id, boolean active) {
        GoPromoCode promo = promos.findById(id).orElseThrow(() -> new com.manzilflow.common.exception.ResourceNotFoundException("Promo not found"));
        promo.setActive(active);
        return PromoResponse.from(promo);
    }
}
