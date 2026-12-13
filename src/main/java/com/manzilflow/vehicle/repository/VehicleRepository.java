package com.manzilflow.vehicle.repository;


import com.manzilflow.vehicle.entity.Vehicle;
import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    List<Vehicle> findAllByCompany(Company company);
    List<Vehicle> findAllByCompanyAndActiveTrueOrderByVehicleNumberAsc(Company company);
    Optional<Vehicle> findByIdAndCompany(Long id, Company company);
    boolean existsByCompanyAndVehicleNumberIgnoreCase(Company company, String vehicleNumber);
    boolean existsByCompanyAndRegistrationNumberIgnoreCase(Company company,
                                                           String registrationNumber);
    long countByCompanyAndActiveTrue(Company company);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.id = :id and v.company = :company")
    Optional<Vehicle> findByIdAndCompanyForUpdate(@Param("id") Long id,
                                                  @Param("company") Company company);
}
