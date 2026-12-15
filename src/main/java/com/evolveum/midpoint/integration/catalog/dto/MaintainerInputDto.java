/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * A maintainer chosen in a request: an existing row by {@code id}, or by category with the
 * username (USER) or organization name (ORG). The display label is output-only, see
 * {@link MaintainerDto}.
 */
public record MaintainerInputDto(
        Long id,
        String username,
        String organizationName,
        MaintainerType category
) implements ValidatedRequest {

    /** maintainers.username */
    public static final int USERNAME_MAX = 355;

    @Override
    public void validate(RequestValidation v) {
        if (id != null && !v.referenceData().maintainerExists(id)) {
            v.reject("id", "Unknown maintainer.");
        }
        if (!v.required("category", category)) {
            return;
        }
        switch (category) {
            case USER -> {
                if (v.required("username", username)) {
                    v.maxLength("username", username, USERNAME_MAX);
                }
            }
            case ORG -> {
                if (v.required("organizationName", organizationName)
                        && v.maxLength("organizationName", organizationName, CatalogRules.TEXT_MAX)
                        && !v.referenceData().organizationExists(organizationName)) {
                    v.reject("organizationName", "Unknown organization.");
                }
            }
            case EVOLVEUM, COMMUNITY -> {
            }
        }
    }
}
