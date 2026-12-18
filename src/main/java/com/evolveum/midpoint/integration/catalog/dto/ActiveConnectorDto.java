/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;

/**
 * DTO for the active connectors listing endpoint.
 * Contains a subset of ApplicationCardDto fields, excluding logo metadata,
 * lifecycle state (always ACTIVE), vote count, and request ID.
 */
public record ActiveConnectorDto(
        String className,               // connector.fully_qualified_class_name
        String bundle                   // connector_bundle.bundle_name
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("className", className)) {
            v.matches("className", className, CatalogRules.CLASS_NAME, "a fully qualified class name");
        }
        v.required("bundle", bundle);
    }
}
