/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.time.Duration;
import java.time.Instant;

import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * What the create-key modal sends.
 */
public record CreateApiKeyRequestDto(
        String name,
        Instant expiresAt   // null: never expires
) implements ValidatedRequest {

    /** The Gravitee application name {@code ic-<user>-<name>} must still fit its 255 characters. */
    public static final int NAME_MAX = 100;
    public static final int MAX_EXPIRATION_DAYS = 180;

    @Override
    public void validate(RequestValidation v) {
        if (v.required("name", name)) {
            v.maxLength("name", name.trim(), NAME_MAX);
        }
        if (expiresAt == null) {
            return;
        }
        Instant now = Instant.now();
        if (!expiresAt.isAfter(now)) {
            v.reject("expiresAt", "Must be in the future.");
        } else if (expiresAt.isAfter(now.plus(Duration.ofDays(MAX_EXPIRATION_DAYS)))) {
            v.reject("expiresAt", "A key may live at most " + MAX_EXPIRATION_DAYS + " days.");
        }
    }
}
