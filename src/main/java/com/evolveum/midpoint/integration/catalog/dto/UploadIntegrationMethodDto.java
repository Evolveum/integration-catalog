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

public record UploadIntegrationMethodDto(
        String displayName,         // integration_method.display_name
        String description,         // integration_method.description
        String limitations,         // integration_method.limitations
        String tutorial,            // integration_method.tutorial
        MaintainerInputDto maintainer, // integration_method.maintainer; null falls back to the connector's
        List<Integer> typeIds,      // integration_method_type.id
        Integer midpointMinVersion, // midpoint_version.id (FK for min version)
        Integer midpointMaxVersion, // midpoint_version.id (FK for max version)
        String appMinVersion,       // integration_method.app_minversion (free text)
        String appMaxVersion        // integration_method.app_maxversion (free text)
) implements ValidatedRequest {

    /** Whether a maintainer is given at all is checked by {@link UploadIntegrationDto}, which knows the fallback. */
    @Override
    public void validate(RequestValidation v) {
        if (v.required("displayName", displayName)) {
            v.maxLength("displayName", displayName, CatalogRules.TEXT_MAX);
        }
        v.maxLength("description", description, IntegrationMethod.DESCRIPTION_MAX);
        v.maxLength("limitations", limitations, IntegrationMethod.LIMITATIONS_MAX);
        v.nested("maintainer", maintainer);
        CatalogRules.methodTypes(v, "typeIds", typeIds);
        CatalogRules.midpointRange(v, "midpointMinVersion", midpointMinVersion,
                "midpointMaxVersion", midpointMaxVersion, true);
        v.maxLength("appMinVersion", appMinVersion, IntegrationMethod.APP_VERSION_MAX);
        v.maxLength("appMaxVersion", appMaxVersion, IntegrationMethod.APP_VERSION_MAX);
    }
}
