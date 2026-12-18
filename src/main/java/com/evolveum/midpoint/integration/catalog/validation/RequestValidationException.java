/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A 400 for a request with invalid values; the error body lists them under {@code errors}
 * (see ClientErrorAttributes).
 */
public class RequestValidationException extends ResponseStatusException {

    public static final String MESSAGE = "The request is invalid.";

    private final List<InvalidField> errors;

    public RequestValidationException(List<InvalidField> errors) {
        super(HttpStatus.BAD_REQUEST, MESSAGE);
        this.errors = List.copyOf(errors);
    }

    public List<InvalidField> getErrors() {
        return errors;
    }
}
