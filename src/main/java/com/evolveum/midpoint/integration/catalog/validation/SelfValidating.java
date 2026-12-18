/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

/**
 * A type that checks its own values; the common part of {@link ValidatedRequest} and
 * {@link ValidatedResponse}, so {@link RequestValidation#nested} and {@link RequestValidation#each}
 * serve both.
 */
public interface SelfValidating {

    /** Reports every invalid value to {@code validation}; must not throw for invalid values. */
    void validate(RequestValidation validation);
}
