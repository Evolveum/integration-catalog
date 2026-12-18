/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.List;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record ObjectClassCapabilityDto(
        String objectName,         // object_class_capabilities.object_name
        List<String> capabilities, // capability.name items
        boolean resourceWide       // resource_wide; objectName is then only a label
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("objectName", objectName);
        v.noNullElements("capabilities", capabilities);
    }
}
