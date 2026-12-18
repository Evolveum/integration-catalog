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
 * A 500 for a response the catalog refused to send because it broke the response rules. The
 * invalid fields are in the message, which goes to the log only: a 5xx body gives just the trace
 * id (see ClientErrorAttributes).
 */
public class ResponseValidationException extends ResponseStatusException {

    private final List<InvalidField> errors;

    public ResponseValidationException(String response, List<InvalidField> errors) {
        super(HttpStatus.INTERNAL_SERVER_ERROR, "Invalid response of " + response + ": " + errors);
        this.errors = List.copyOf(errors);
    }

    public List<InvalidField> getErrors() {
        return errors;
    }
}
