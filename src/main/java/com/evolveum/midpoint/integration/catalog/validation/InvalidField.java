/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

/**
 * One rejected value of a request.
 *
 * @param field path in the request, e.g. {@code integrationMethod.typeIds[1]}
 * @param message written for the client
 */
public record InvalidField(String field, String message) {
}
