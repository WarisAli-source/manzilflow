package com.manzilflow.ondemand.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.Customer;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GoOrderRepository extends JpaRepository<GoOrder, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<GoOrder> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    List<GoOrder> findAllByCustomerOrderByIdDesc(Customer customer);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    List<GoOrder> findAllByOrderByIdDesc();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    Page<GoOrder> findAllByOrderByIdDesc(Pageable pageable);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    List<GoOrder> findAllByDriverOrderByIdDesc(Driver driver);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    Page<GoOrder> findByDriverAndStatusOrderByIdDesc(Driver driver, GoStatus status, Pageable pageable);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    List<GoOrder> findAllByDriverAndStatusInOrderByIdDesc(Driver driver, Collection<GoStatus> statuses);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"customer", "driver"})
    List<GoOrder> findTop50ByStatusOrderByIdAsc(GoStatus status);

    long countByStatus(GoStatus status);

    long countByDriverAndStatus(Driver driver, GoStatus status);

    boolean existsByDriverAndStatusIn(Driver driver, Collection<GoStatus> statuses);

    boolean existsByDriverAndStatusInAndIdNot(Driver driver, Collection<GoStatus> statuses,
                                               Long id);

    /** Ids of drivers holding a job in one of the given statuses (the busy set). */
    @Query("select distinct o.driver.id from GoOrder o "
            + "where o.driver is not null and o.status in :statuses")
    List<Long> findDriverIdsByStatusIn(@Param("statuses") Collection<GoStatus> statuses);

    @Query("select avg(o.rating), count(o.rating) from GoOrder o where o.driver = :driver and o.rating is not null")
    List<Object[]> ratingStats(@Param("driver") Driver driver);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from GoOrder o where o.id = :id")
    Optional<GoOrder> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from GoOrder o where o.id = :id and o.customer.id = :customerId")
    Optional<GoOrder> findByIdAndCustomerIdForUpdate(@Param("id") Long id,
                                                    @Param("customerId") Long customerId);
}
