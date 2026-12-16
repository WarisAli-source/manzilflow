package com.manzilflow.ops.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ops.entity.CodEntry;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodEntryRepository extends JpaRepository<CodEntry, Long> {
    Optional<CodEntry> findByShipment(Shipment shipment);
    List<CodEntry> findAllByCompanyOrderByIdDesc(Company company);
    List<CodEntry> findAllByDriverAndCollectedAtNotNullAndHandedOverAtNullOrderByIdDesc(Driver driver);
}
