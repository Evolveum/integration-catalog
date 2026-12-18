/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.Arrays;
import java.util.Set;

import com.evolveum.midpoint.integration.catalog.object.ApplicationTag;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * A tag the publish wizard puts on an application, found or created by name and type.
 *
 * @param tagType an {@code ApplicationTag.ApplicationTagType} name
 */
public record ApplicationTagInputDto(
        String name,
        String tagType
) implements ValidatedRequest {

    /** The deployment choices of the forms; "both" stands for the other two. */
    public static final Set<String> DEPLOYMENT_NAMES = Set.of("on-premise", "cloud-based", "both");

    @Override
    public void validate(RequestValidation v) {
        if (v.required("name", name)) {
            v.maxLength("name", name, CatalogRules.TEXT_MAX);
        }
        if (!v.required("tagType", tagType)) {
            return;
        }
        if (Arrays.stream(ApplicationTag.ApplicationTagType.values()).noneMatch(type -> type.name().equals(tagType))) {
            v.reject("tagType", "Unknown tag type.");
        } else if (ApplicationTag.ApplicationTagType.DEPLOYMENT.name().equals(tagType)
                && name != null && !DEPLOYMENT_NAMES.contains(name)) {
            v.reject("name", "Must be one of " + String.join(", ", DEPLOYMENT_NAMES.stream().sorted().toList()) + ".");
        }
    }
}
