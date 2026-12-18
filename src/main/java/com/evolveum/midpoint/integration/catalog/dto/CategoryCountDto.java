/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record CategoryCountDto(
        String displayName, // application_tag.display_name (where tag_type = CATEGORY)
        Long count          // computed: count of application_application_tag rows
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("displayName", displayName);
        if (v.required("count", count)) {
            v.notNegative("count", count);
        }
    }
}
