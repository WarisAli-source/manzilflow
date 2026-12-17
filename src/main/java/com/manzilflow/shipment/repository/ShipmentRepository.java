package com.manzilflow.shipment.repository;


import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.shipment.entity.ShipmentStatus;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.time.LocalDate;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.vehicle.entity.Vehicle;
import com.manzilflow.customer.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface ShipmentRepository extends JpaRepository<Shipment, Long>,
        JpaSpecificationExecutor<Shipment> {
    List<Shipment> findAllByCompanyOrderByCreatedAtDesc(Company company);
    List<Shipment> findAllByCompanyAndStatusInOrderByCreatedAtDesc(
            Company company, List<ShipmentStatus> statuses);
    List<Shipment> findAllByCustomerOrderByCreatedAtDesc(Customer customer);
    List<Shipment> findAllByCustomerPhoneAndCustomerIsNullOrderByCreatedAtDesc(
            String customerPhone);
    List<Shipment> findAllByCompanyAndAssignedDriverOrderByCreatedAtDesc(
            Company company, Driver assignedDriver);
    Optional<Shipment> findByIdAndCompany(Long id, Company company);
    Optional<Shipment> findByIdAndCustomer_Id(Long id, Long customerId);
    Optional<Shipment> findByIdAndCustomerPhoneAndCustomerIsNull(
            Long id, String customerPhone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from Shipment s
            where s.id = :id and s.customerPhone = :customerPhone and s.customer is null
            """)
    Optional<Shipment> findByIdAndCustomerPhoneAndCustomerIsNullForUpdate(
            @Param("id") Long id, @Param("customerPhone") String customerPhone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shipment s where s.id = :id and s.customer.id = :customerId")
    Optional<Shipment> findByIdAndCustomerForUpdate(@Param("id") Long id,
                                                    @Param("customerId") Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shipment s where s.id = :id and s.company = :company")
    Optional<Shipment> findByIdAndCompanyForUpdate(@Param("id") Long id,
                                                   @Param("company") Company company);
    Optional<Shipment> findByShipmentNumber(String shipmentNumber);
    Optional<Shipment> findByShipmentNumberAndPublicTrackingToken(
            String shipmentNumber, String publicTrackingToken);
    long countByCompany(Company company);

    long countByCompanyAndAssignedDriverAndStatusAndUpdatedAtGreaterThanEqualAndUpdatedAtLessThan(
            Company company, Driver driver, ShipmentStatus status, Instant start, Instant end);

    java.util.Optional<Shipment> findFirstByCompanyOrderByCreatedAtDesc(Company company);
    long countByCompanyAndStatus(Company company, ShipmentStatus status);
    long countByCompanyAndStatusIn(Company company, List<ShipmentStatus> statuses);
    long countByCompanyAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            Company company, Instant start, Instant end);
    long countByCompanyAndStatusInAndEstimatedDeliveryDateBefore(
            Company company, List<ShipmentStatus> statuses, LocalDate before);

    boolean existsByCompanyAndAssignedDriverAndStatusInAndIdNot(
            Company company, Driver driver, List<ShipmentStatus> statuses, Long id);

    boolean existsByCompanyAndAssignedVehicleAndStatusInAndIdNot(
            Company company, Vehicle vehicle, List<ShipmentStatus> statuses, Long id);

    @Query("""
            select distinct s.assignedDriver.id from Shipment s
            where s.company = :company and s.assignedDriver is not null
              and s.status in :statuses
            """)
    List<Long> findAssignedDriverIds(@Param("company") Company company,
                                    @Param("statuses") List<ShipmentStatus> statuses);

    @Query("""
            select distinct s.assignedVehicle.id from Shipment s
            where s.company = :company and s.assignedVehicle is not null
              and s.status in :statuses
            """)
    List<Long> findAssignedVehicleIds(@Param("company") Company company,
                                      @Param("statuses") List<ShipmentStatus> statuses);

    List<Shipment> findAllByEstimatedDeliveryDateBeforeAndStatusNotIn(
            LocalDate estimatedDeliveryDate, List<ShipmentStatus> statuses);
}
