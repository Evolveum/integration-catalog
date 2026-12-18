/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record SignatureDto(
        String keyId,
        String value
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("keyId", keyId);
        v.required("value", value);
    }
}
