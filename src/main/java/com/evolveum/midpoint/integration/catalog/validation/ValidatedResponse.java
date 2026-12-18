/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

/**
 * A response body that checks its own values. {@link ResponseValidationAdvice} calls it right
 * before the body is written, so the catalog never sends a value that breaks its own rules; nested
 * response types are checked through {@link RequestValidation#nested} and
 * {@link RequestValidation#each}. Lookups are not available: a list response would run them once
 * per element.
 */
public interface ValidatedResponse extends SelfValidating {
}
