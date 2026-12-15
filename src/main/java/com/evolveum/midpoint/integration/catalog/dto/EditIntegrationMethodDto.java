/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.IntegrationMethod;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

import java.util.List;

public record EditIntegrationMethodDto(
        String displayName,                                          // integration_method.display_name
        String description,                                          // integration_method.description
        String limitations,                                          // integration_method.limitations
        String tutorial,                                             // integration_method.tutorial
        List<Integer> typeIds,                                       // integration_method_type.id; null leaves the types as they are
        List<IntegrationMethodObjectCapabilitiesDto> capabilities, // integration_method_capability + items
        Boolean minorBump,                                           // true → "Save": next minor (2.0 → 2.1), in place on a draft; false → "Save as new version": highest major of the method + 1 (→ 3.0)
        Integer midpointMinVersion,                                  // integration_method.midpoint_minversion (FK → midpoint_version.id)
        Integer midpointMaxVersion,                                  // integration_method.midpoint_maxversion (FK → midpoint_version.id)
        String appMinVersion,                                        // integration_method.app_minversion (free text)
        String appMaxVersion,                                        // integration_method.app_maxversion (free text)
        MaintainerInputDto maintainer                                // integration_method.maintainer; null keeps the source revision's
) implements ValidatedRequest {

    @Override
    public void validate(RequestValidation v) {
        if (v.required("displayName", displayName)) {
            v.maxLength("displayName", displayName, CatalogRules.TEXT_MAX);
        }
        v.maxLength("description", description, IntegrationMethod.DESCRIPTION_MAX);
        v.maxLength("limitations", limitations, IntegrationMethod.LIMITATIONS_MAX);
        CatalogRules.methodTypes(v, "typeIds", typeIds);
        // A missing list would leave the new revision without capabilities.
        if (v.required("capabilities", capabilities)) {
            CatalogRules.methodCapabilities(v, "capabilities", capabilities, CatalogRules.TEXT_MAX);
        }
        v.required("minorBump", minorBump);
        CatalogRules.midpointRange(v, "midpointMinVersion", midpointMinVersion,
                "midpointMaxVersion", midpointMaxVersion, true);
        v.maxLength("appMinVersion", appMinVersion, IntegrationMethod.APP_VERSION_MAX);
        v.maxLength("appMaxVersion", appMaxVersion, IntegrationMethod.APP_VERSION_MAX);
        if (v.required("maintainer", maintainer)) {
            v.nested("maintainer", maintainer);
        }
    }
}
