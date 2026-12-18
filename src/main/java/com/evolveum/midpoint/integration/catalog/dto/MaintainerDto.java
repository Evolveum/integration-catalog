/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * A maintainer as the API returns it. Which of {@code username} and {@code organizationName} is
 * filled follows the category, as on the row itself; requests use {@link MaintainerInputDto}.
 */
public record MaintainerDto(
        Long id,
        String username,
        String organizationName,
        MaintainerType category,
        String label
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        // No id rule: a candidate from the directory has no row yet.
        v.required("category", category);
        v.required("label", label);
        if (category == MaintainerType.USER) {
            v.required("username", username);
        } else if (category == MaintainerType.ORG) {
            v.required("organizationName", organizationName);
        }
    }
}
