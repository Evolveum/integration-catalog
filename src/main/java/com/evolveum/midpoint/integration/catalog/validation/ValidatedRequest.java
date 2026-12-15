/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

/**
 * A request body that checks its own values. {@link RequestValidationAdvice} calls it right after
 * the body is read, before any controller code; nested request types are checked through
 * {@link RequestValidation#nested} and {@link RequestValidation#each}.
 */
public interface ValidatedRequest {

    /** Reports every invalid value to {@code validation}; must not throw for invalid input. */
    void validate(RequestValidation validation);
}
