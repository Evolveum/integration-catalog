/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record AllowedConnectorsListDto(
        SignedActiveConnectorsListDto allowedConnectorsList
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("allowedConnectorsList", allowedConnectorsList)) {
            v.nested("allowedConnectorsList", allowedConnectorsList);
        }
    }
}
