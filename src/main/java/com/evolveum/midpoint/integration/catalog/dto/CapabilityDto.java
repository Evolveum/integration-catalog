/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record CapabilityDto(
        String name,              // capability.name
        String globality,         // capability.globality
        Integer displayOrder,     // capability.display_order
        boolean offeredForMethod  // capability.offered_for_method
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("name", name);
        v.notNegative("displayOrder", displayOrder);
    }
}
