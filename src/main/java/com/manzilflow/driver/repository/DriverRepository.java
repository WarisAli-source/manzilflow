package com.manzilflow.driver.repository;


import com.manzilflow.driver.entity.Driver;
import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface DriverRepository extends JpaRepository<Driver, Long> {
    List<Driver> findAllByCompany(Company company);
    List<Driver> findAllByCompanyAndActiveTrueOrderByFirstNameAscLastNameAsc(Company company);
    Optional<Driver> findByIdAndCompany(Long id, Company company);
    boolean existsByCompanyAndDriverCodeIgnoreCase(Company company, String driverCode);
    long countByCompanyAndActiveTrue(Company company);

    /** Narrows drivers by the last digits of their number; callers compare the whole number. */
    @Query("""
            select d from Driver d
            where replace(replace(replace(replace(d.phoneNumber, ' ', ''), '-', ''), '(', ''), ')', '')
                  like concat('%', :suffix)
            """)
    List<Driver> findAllByPhoneSuffix(@Param("suffix") String suffix);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Driver d where d.id = :id and d.company = :company")
    Optional<Driver> findByIdAndCompanyForUpdate(@Param("id") Long id,
                                                 @Param("company") Company company);
}
