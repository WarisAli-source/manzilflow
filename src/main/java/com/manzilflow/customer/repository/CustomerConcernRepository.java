package com.manzilflow.customer.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.entity.CustomerConcern;
import com.manzilflow.customer.entity.ConcernStatus;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerConcernRepository extends JpaRepository<CustomerConcern, Long> {
    List<CustomerConcern> findAllByCustomerOrderByCreatedAtDesc(Customer customer);
    Optional<CustomerConcern> findByIdAndCustomer(Long id, Customer customer);
    List<CustomerConcern> findAllByShipment_CompanyAndStatusOrderByCreatedAtAsc(
            com.manzilflow.company.entity.Company company, ConcernStatus status);
    List<CustomerConcern> findAllByShipment_CompanyOrderByCreatedAtAsc(
            com.manzilflow.company.entity.Company company);
    Optional<CustomerConcern> findByIdAndShipment_Company(Long id,
            com.manzilflow.company.entity.Company company);
    Optional<CustomerConcern> findByShipmentAndCustomer(Shipment shipment, Customer customer);
}
