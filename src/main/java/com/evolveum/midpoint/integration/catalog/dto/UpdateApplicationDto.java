/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * DTO representing the mutable metadata of an application that may be changed
 * by a {@code PATCH /api/applications/{id}} request.
 *
 * Only superusers are allowed to submit updates. The logo is not part of this
 * DTO and must be uploaded separately via {@code POST /api/applications/{id}/logo}.
 */

public record UpdateApplicationDto(
        String displayName,     // null keeps the current one
        String description      // null keeps the current one
) implements ValidatedRequest {

    /** The edit form's minimum. */
    public static final int DISPLAY_NAME_MIN = 3;

    @Override
    public void validate(RequestValidation v) {
        if (displayName != null) {
            if (displayName.isBlank() || displayName.trim().length() < DISPLAY_NAME_MIN) {
                v.reject("displayName", "At least " + DISPLAY_NAME_MIN + " characters.");
            } else {
                v.maxLength("displayName", displayName, Application.DISPLAY_NAME_MAX);
            }
        }
        v.maxLength("description", description, Application.DESCRIPTION_MAX);
    }
}