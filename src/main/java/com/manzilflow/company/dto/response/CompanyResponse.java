package com.manzilflow.company.dto.response;


import com.manzilflow.company.entity.Company;
public record CompanyResponse(
        Long id,
        String name,
        String email,
        String phone,
        String gstNumber,
        String address,
        boolean active,
        String planName,
        Integer maxDrivers,
        Integer maxShipmentsPerMonth,
        String brandColor,
        boolean hasLogo
) {
    public static CompanyResponse from(Company company) {
        return new CompanyResponse(
                company.getId(),
                company.getName(),
                company.getEmail(),
                company.getPhone(),
                company.getGstNumber(),
                company.getAddress(),
                company.isActive(),
                company.getPlanName(),
                company.getMaxDrivers(),
                company.getMaxShipmentsPerMonth(),
                company.getBrandColor(),
                company.getLogoStorageName() != null
        );
    }
}
