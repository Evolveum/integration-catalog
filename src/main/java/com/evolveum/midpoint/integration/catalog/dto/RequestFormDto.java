/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

import java.util.List;

/**
 * DTO for request form submissions that create both an Application and a Request.
 * Created by TomasS.
 */
public record RequestFormDto(
        String integrationApplicationName,            // → application.display_name
        String deploymentType,                        // → application_tag (DEPLOYMENT type)
        String description,                           // → application.description
        String integrationNeed,                       // → request.integration_need
        Integer integrationMethodTypeId,              // → request.integration_method_type_id
        String systemVersion,                         // request context field
        String contactEmail,                          // request context field
        Boolean openToCollaborate,                    // request context field
        List<IntegrationMethodObjectCapabilitiesDto> capabilities // → object_class_capabilities
) implements ValidatedRequest {

    /** object_class_capabilities.object_name, narrower than the method's own column. */
    public static final int OBJECT_CLASS_MAX = 30;
    /** request.system_version */
    public static final int SYSTEM_VERSION_MAX = 20;
    /** request.mail */
    public static final int CONTACT_EMAIL_MAX = 50;

    @Override
    public void validate(RequestValidation v) {
        if (v.required("integrationApplicationName", integrationApplicationName)) {
            v.maxLength("integrationApplicationName", integrationApplicationName, Application.DISPLAY_NAME_MAX);
        }
        if (!CatalogRules.isBlank(deploymentType) && !ApplicationTagInputDto.DEPLOYMENT_NAMES.contains(deploymentType)) {
            v.reject("deploymentType", "Must be one of both, cloud-based, on-premise.");
        }
        if (v.required("description", description)) {
            v.maxLength("description", description, Application.DESCRIPTION_MAX);
        }
        v.required("integrationNeed", integrationNeed);
        if (v.required("integrationMethodTypeId", integrationMethodTypeId)
                && !v.referenceData().integrationMethodTypeExists(integrationMethodTypeId)) {
            v.reject("integrationMethodTypeId", "Unknown integration method type.");
        }
        v.maxLength("systemVersion", systemVersion, SYSTEM_VERSION_MAX);
        if (!CatalogRules.isBlank(contactEmail) && v.maxLength("contactEmail", contactEmail, CONTACT_EMAIL_MAX)) {
            v.matches("contactEmail", contactEmail, CatalogRules.EMAIL, "an e-mail address");
        }
        v.required("openToCollaborate", openToCollaborate);
        CatalogRules.methodCapabilities(v, "capabilities", capabilities, OBJECT_CLASS_MAX);
    }
}
