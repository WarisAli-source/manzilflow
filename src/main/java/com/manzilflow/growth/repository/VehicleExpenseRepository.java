package com.manzilflow.growth.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.growth.entity.*;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.shipment.entity.Shipment;
import com.manzilflow.vehicle.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleExpenseRepository extends JpaRepository<VehicleExpense, Long> {
    Optional<VehicleExpense> findByIdAndCompany(Long id, Company company);
    List<VehicleExpense> findAllByCompanyOrderByExpenseDateDescIdDesc(Company company);
}
