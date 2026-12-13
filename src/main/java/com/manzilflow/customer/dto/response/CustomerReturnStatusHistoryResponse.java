package com.manzilflow.customer.dto.response;

import java.time.Instant;

import com.manzilflow.customer.entity.CustomerReturnStatus;
import com.manzilflow.customer.entity.CustomerReturnStatusHistory;

public record CustomerReturnStatusHistoryResponse(
        CustomerReturnStatus oldStatus,
        CustomerReturnStatus newStatus,
        String remarks,
        String actorName,
        Instant changedAt
) {
    public static CustomerReturnStatusHistoryResponse from(
            CustomerReturnStatusHistory history) {
        String actorName = history.getActorUser() != null
                ? history.getActorUser().getFirstName() + " "
                + history.getActorUser().getLastName()
                : history.getActorCustomer() != null
                ? history.getActorCustomer().getPhoneNumber()
                : "System";
        return new CustomerReturnStatusHistoryResponse(
                history.getOldStatus(), history.getNewStatus(), history.getRemarks(),
                actorName, history.getChangedAt());
    }
}
