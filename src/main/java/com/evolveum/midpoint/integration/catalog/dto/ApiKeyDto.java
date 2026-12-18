/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.GraviteeApiKey;

import java.time.Instant;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * One API key as the settings page lists it; carries no key material.
 */
public record ApiKeyDto(
        String id,
        String name,
        Instant createdAt,
        Instant lastUsedAt,
        Instant expiresAt,
        Instant revokedAt,
        String keyHint,
        Instant replacedAt
) implements ValidatedResponse {

    public static ApiKeyDto of(GraviteeApiKey key) {
        return new ApiKeyDto(
                key.getId().toString(),
                key.getApplication().getName(),
                key.getCreatedAt(),
                null,
                key.getExpiresAt(),
                key.getRevokedAt(),
                key.getKeyHint(),
                key.getReplacedAt());
    }

    @Override
    public void validate(RequestValidation v) {
        v.required("id", id);
        v.required("name", name);
        v.required("createdAt", createdAt);
    }
}
