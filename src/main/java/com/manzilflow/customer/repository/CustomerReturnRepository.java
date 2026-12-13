package com.manzilflow.customer.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerReturn;
import com.manzilflow.customer.entity.CustomerReturnStatus;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.vehicle.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface CustomerReturnRepository extends JpaRepository<CustomerReturn, Long> {
    boolean existsByShipment_Id(Long shipmentId);

    List<CustomerReturn> findAllByCustomerOrderByCreatedAtDesc(Customer customer);

    List<CustomerReturn> findAllByShipment_CompanyOrderByCreatedAtDesc(Company company);

    List<CustomerReturn> findAllByShipment_CompanyAndStatusOrderByCreatedAtDesc(
            Company company, CustomerReturnStatus status);

    Optional<CustomerReturn> findByIdAndShipment_Company(Long id, Company company);

    Optional<CustomerReturn> findByIdAndCustomer(Long id, Customer customer);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from CustomerReturn r where r.id = :id and r.customer = :customer")
    Optional<CustomerReturn> findByIdAndCustomerForUpdate(
            @Param("id") Long id, @Param("customer") Customer customer);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from CustomerReturn r
            where r.id = :id and r.shipment.company = :company
            """)
    Optional<CustomerReturn> findByIdAndShipment_CompanyForUpdate(
            @Param("id") Long id, @Param("company") Company company);

    List<CustomerReturn> findAllByAssignedDriverAndStatusInOrderByUpdatedAtDesc(
            Driver assignedDriver, List<CustomerReturnStatus> statuses);

    boolean existsByShipment_CompanyAndAssignedDriverAndStatusInAndIdNot(
            Company company, Driver assignedDriver, List<CustomerReturnStatus> statuses,
            Long id);

    boolean existsByShipment_CompanyAndAssignedVehicleAndStatusInAndIdNot(
            Company company, Vehicle assignedVehicle, List<CustomerReturnStatus> statuses,
            Long id);
}
