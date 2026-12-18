/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * State of the support-portal work package backing a revision's review, as the approval dialog needs it.
 */
public record SupportTicketDto(
        boolean configured,
        Integer ticketId,
        String url,
        String status,
        boolean approvalReady,
        boolean rejectionReady,
        String error
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.notNegative("ticketId", ticketId);
    }
}
