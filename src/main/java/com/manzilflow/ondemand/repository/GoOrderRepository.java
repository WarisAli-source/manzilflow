package com.manzilflow.ondemand.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.manzilflow.customer.entity.Customer;
import com.manzilflow.driver.entity.Driver;
import com.manzilflow.ondemand.entity.GoOrder;
import com.manzilflow.ondemand.entity.GoStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GoOrderRepository extends JpaRepository<GoOrder, Long> {
    List<GoOrder> findAllByCustomerOrderByIdDesc(Customer customer);
    List<GoOrder> findAllByOrderByIdDesc();
    List<GoOrder> findAllByDriverOrderByIdDesc(Driver driver);
    List<GoOrder> findAllByDriverAndStatusInOrderByIdDesc(Driver driver, Collection<GoStatus> statuses);

    List<GoOrder> findAllByStatusOrderByIdAsc(GoStatus status);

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
