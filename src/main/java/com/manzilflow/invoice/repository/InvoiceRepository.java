package com.manzilflow.invoice.repository;


import com.manzilflow.invoice.entity.Invoice;
import com.manzilflow.invoice.entity.PaymentStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

import com.manzilflow.company.entity.Company;
import com.manzilflow.shipment.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    @Query("select coalesce(sum(i.totalAmount), 0) from Invoice i "
            + "where i.company = :company and i.shipment.assignedVehicle = :vehicle")
    BigDecimal sumTotalByVehicle(@Param("company") Company company,
                                 @Param("vehicle") com.manzilflow.vehicle.entity.Vehicle vehicle);

    List<Invoice> findAllByCompanyAndInvoiceDateBetween(Company company,
                                                        java.time.LocalDate from,
                                                        java.time.LocalDate to);

    List<Invoice> findAllByCompanyOrderByCreatedAtDesc(Company company);
    Optional<Invoice> findByIdAndCompany(Long id, Company company);
    Optional<Invoice> findByShipmentAndCompany(Shipment shipment, Company company);
    boolean existsByShipmentAndCompany(Shipment shipment, Company company);

    @Query("select coalesce(sum(invoice.totalAmount), 0) from Invoice invoice "
            + "where invoice.company = :company")
    BigDecimal sumTotalAmountByCompany(@Param("company") Company company);

    @Query("select coalesce(sum(invoice.totalAmount), 0) from Invoice invoice "
            + "where invoice.company = :company and invoice.paymentStatus in :statuses")
    BigDecimal sumTotalAmountByCompanyAndPaymentStatusIn(
            @Param("company") Company company,
            @Param("statuses") Collection<PaymentStatus> statuses);

    @Query("select coalesce(sum(payment.amount), 0) from InvoicePayment payment "
            + "where payment.invoice.company = :company "
            + "and payment.invoice.paymentStatus in :statuses")
    BigDecimal sumPaymentsByCompanyAndPaymentStatusIn(
            @Param("company") Company company,
            @Param("statuses") Collection<PaymentStatus> statuses);

    long countByCompanyAndPaymentStatusIn(Company company,
                                          Collection<PaymentStatus> statuses);

    List<Invoice> findAllByPaymentStatusInAndDueDateBefore(
            Collection<PaymentStatus> statuses, LocalDate before);

    List<Invoice> findAllByPaymentStatusInAndDueDateBetween(
            Collection<PaymentStatus> statuses, LocalDate start, LocalDate end);
}
