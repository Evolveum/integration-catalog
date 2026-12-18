/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.List;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * The application part of a publish: an existing application by {@code id}, or a new one. Only
 * what the wizard may set; name, lifecycle state and logo are the server's.
 */
public record PublishApplicationDto(
        UUID id,                            // application.id; null creates a new application
        String displayName,                 // application.display_name (new application only)
        String description,                 // application.description (new application only)
        List<String> origins,               // country_of_origin names, found or created
        List<ApplicationTagInputDto> tags   // application_tag, found or created
) implements ValidatedRequest {

    public PublishApplicationDto withTags(List<ApplicationTagInputDto> tags) {
        return new PublishApplicationDto(id, displayName, description, origins, tags);
    }

    /** Name and description of an existing application are not changed by a publish, so not checked. */
    @Override
    public void validate(RequestValidation v) {
        if (id != null) {
            if (!v.referenceData().applicationExists(id)) {
                v.reject("id", "Unknown application.");
            }
        } else {
            if (v.required("displayName", displayName)) {
                v.maxLength("displayName", displayName, Application.DISPLAY_NAME_MAX);
            }
            v.maxLength("description", description, Application.DESCRIPTION_MAX);
        }
        if (v.noNullElements("origins", origins) && origins != null) {
            for (int i = 0; i < origins.size(); i++) {
                if (v.required("origins[" + i + "]", origins.get(i))) {
                    v.maxLength("origins[" + i + "]", origins.get(i), CatalogRules.TEXT_MAX);
                }
            }
        }
        v.each("tags", tags);
    }
}
