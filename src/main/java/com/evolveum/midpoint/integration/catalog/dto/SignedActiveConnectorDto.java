/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.List;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record SignedActiveConnectorDto(
        ActiveConnectorDto connector,
        List<SignatureDto> signature
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("connector", connector)) {
            v.nested("connector", connector);
        }
        v.each("signature", signature);
    }
}
