package com.manzilflow.customer.dto.response;

import java.time.Instant;

import com.manzilflow.customer.entity.CustomerShipmentInvitationEvent;
import com.manzilflow.customer.entity.CustomerShipmentInvitationEventType;

public record CustomerShipmentInvitationEventResponse(
        Long id,
        Long invitationId,
        CustomerShipmentInvitationEventType eventType,
        Long actorUserId,
        Long actorCustomerId,
        String detail,
        Instant occurredAt
) {
    public static CustomerShipmentInvitationEventResponse from(
            CustomerShipmentInvitationEvent event) {
        return new CustomerShipmentInvitationEventResponse(
                event.getId(),
                event.getInvitation() == null ? null : event.getInvitation().getId(),
                event.getEventType(),
                event.getActorUser() == null ? null : event.getActorUser().getId(),
                event.getActorCustomer() == null ? null : event.getActorCustomer().getId(),
                event.getDetail(),
                event.getOccurredAt());
    }
}
