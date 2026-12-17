package com.manzilflow.ops.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ops.entity.CodEntry;
import com.manzilflow.shipment.entity.Shipment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CodEntryRepository extends JpaRepository<CodEntry, Long> {
    Optional<CodEntry> findByShipment(Shipment shipment);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CodEntry e where e.id = :id")
    Optional<CodEntry> findByIdForUpdate(@Param("id") Long id);
    List<CodEntry> findAllByCompanyOrderByIdDesc(Company company);
    List<CodEntry> findAllByDriverAndCollectedAtNotNullAndHandedOverAtNullOrderByIdDesc(Driver driver);
}
