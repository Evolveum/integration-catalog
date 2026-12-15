/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

public record IntegrationMethodCapabilityGroupDto(
        String objectClass,           // object_class_capabilities.object_name
        List<String> capabilityNames, // capability.name via integration_method_capability_item / conn_version_capability_item
        Boolean resourceWide          // conn_version_capability.resource_wide; objectClass is then only a label
) implements ValidatedRequest {

    @Override
    public void validate(RequestValidation v) {
        v.required("resourceWide", resourceWide);
        if (!Boolean.TRUE.equals(resourceWide) && v.required("objectClass", objectClass)) {
            v.maxLength("objectClass", objectClass, CatalogRules.TEXT_MAX);
        }
        if (!v.requiredNonEmpty("capabilityNames", capabilityNames)
                || !v.noNullElements("capabilityNames", capabilityNames)) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < capabilityNames.size(); i++) {
            String name = capabilityNames.get(i);
            if (!seen.add(name)) {
                v.reject("capabilityNames[" + i + "]", "Listed twice.");
            } else if (!v.referenceData().capabilityExists(name)) {
                v.reject("capabilityNames[" + i + "]", "Unknown capability.");
            }
        }
    }
}
