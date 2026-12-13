package com.manzilflow.shipment.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.shipment.entity.ShipmentStatus;
import com.manzilflow.shipment.entity.DriverLocation;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DriverLocationRepository extends JpaRepository<DriverLocation, Long> {

    Optional<DriverLocation> findFirstByShipmentOrderByRecordedAtDescIdDesc(Shipment shipment);

    List<DriverLocation> findTop100ByShipmentOrderByRecordedAtDescIdDesc(Shipment shipment);

    @Query("""
            select location from DriverLocation location
            where location.shipment.company = :company
              and location.shipment.status in :statuses
              and not exists (
                  select newer.id from DriverLocation newer
                  where newer.shipment = location.shipment
                    and (newer.recordedAt > location.recordedAt
                         or (newer.recordedAt = location.recordedAt
                             and newer.id > location.id))
              )
            """)
    List<DriverLocation> findLatestByCompanyAndShipmentStatusIn(
            @Param("company") Company company,
            @Param("statuses") List<ShipmentStatus> statuses);
}
