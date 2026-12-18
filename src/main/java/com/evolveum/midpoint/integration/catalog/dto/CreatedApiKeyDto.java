/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * The answer to a key creation, and the only response ever carrying the value: nothing stores it,
 * so it cannot be shown again.
 */
public record CreatedApiKeyDto(ApiKeyDto key, String value, boolean expirationAccepted) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("key", key)) {
            v.nested("key", key);
        }
        v.required("value", value);
    }
}
