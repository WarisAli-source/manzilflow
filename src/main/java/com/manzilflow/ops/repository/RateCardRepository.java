package com.manzilflow.ops.repository;

import java.util.List;
import java.util.Optional;

import com.manzilflow.company.entity.Company;
import com.manzilflow.ops.entity.RateCard;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateCardRepository extends JpaRepository<RateCard, Long> {
    List<RateCard> findAllByCompanyOrderByMaxWeightKgAscIdAsc(Company company);
    Optional<RateCard> findByIdAndCompany(Long id, Company company);
}
