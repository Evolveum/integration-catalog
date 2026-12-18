/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;

/** One license the catalog accepts, so the UI offers and labels exactly the backend's list. */
public record LicenseTypeDto(
        String name,        // ConnectorBundle.LicenseType constant, what the API sends and stores
        String displayName  // how it is shown
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("name", name)) {
            v.oneOf("name", name, ConnectorBundle.LicenseType.class);
        }
        v.required("displayName", displayName);
    }
}
