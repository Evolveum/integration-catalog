/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import java.util.Arrays;
import com.evolveum.midpoint.integration.catalog.security.CatalogRole;

/**
 * The authenticated user's profile as the frontend sees it. Mostly OIDC claims, so a claim the
 * provider does not emit arrives here as null.
 */
public record CurrentUserDto(
        String username,
        String firstName,
        String lastName,
        String email,
        String role,
        String organizationName,
        String organizationDisplayName
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("username", username);
        if (v.required("role", role) && Arrays.stream(CatalogRole.values())
                .noneMatch(known -> known.getIdentifier().equals(role))) {
            v.reject("role", "Unknown value.");
        }
    }
}
