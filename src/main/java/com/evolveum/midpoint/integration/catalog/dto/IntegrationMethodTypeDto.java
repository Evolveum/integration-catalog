/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.IntegrationMethodType;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record IntegrationMethodTypeDto(
        Integer id,          // integration_method_type.id
        String displayName,  // integration_method_type.display_name
        String description   // integration_method_type.description
) implements ValidatedResponse {

    public static IntegrationMethodTypeDto from(IntegrationMethodType type) {
        return new IntegrationMethodTypeDto(type.getId(), type.getDisplayName(), type.getDescription());
    }

    @Override
    public void validate(RequestValidation validation) {
        validation.required("id", id);
        validation.required("displayName", displayName);
    }
}
