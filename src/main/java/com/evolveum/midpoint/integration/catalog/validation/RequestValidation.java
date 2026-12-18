/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Collects the invalid values of one request, so the client gets all of them in one 400 instead
 * of one per attempt; {@link ResponseValidationAdvice} uses it for responses too. A view made by {@link #at} shares the list and prefixes field names, which
 * lets a nested type report its fields without knowing where it sits in the request.
 */
public final class RequestValidation {

    private final ReferenceData referenceData;
    private final String prefix;
    private final List<InvalidField> errors;

    /** For checks that need no lookups. */
    public RequestValidation() {
        this(ReferenceData.NONE);
    }

    public RequestValidation(ReferenceData referenceData) {
        this(referenceData, "", new ArrayList<>());
    }

    private RequestValidation(ReferenceData referenceData, String prefix, List<InvalidField> errors) {
        this.referenceData = referenceData;
        this.prefix = prefix;
        this.errors = errors;
    }

    /** A view whose field names start with {@code field}. */
    public RequestValidation at(String field) {
        return new RequestValidation(referenceData, path(field), errors);
    }

    /** The catalog rows that ids and names in the request must match. */
    public ReferenceData referenceData() {
        return referenceData;
    }

    public void reject(String field, String message) {
        errors.add(new InvalidField(path(field), message));
    }

    /** Present: not null, and for text not blank. */
    public boolean required(String field, Object value) {
        if (value == null || value instanceof String text && text.isBlank()) {
            reject(field, "Required.");
            return false;
        }
        return true;
    }

    /** Present and with at least one element. */
    public boolean requiredNonEmpty(String field, Collection<?> values) {
        if (values == null || values.isEmpty()) {
            reject(field, "At least one value is required.");
            return false;
        }
        return true;
    }

    /** Passes for null; presence is a separate check. */
    public boolean maxLength(String field, String value, int max) {
        if (value != null && value.length() > max) {
            reject(field, "At most " + max + " characters.");
            return false;
        }
        return true;
    }

    /**
     * Passes for null; presence is a separate check.
     *
     * @param expected what a valid value looks like, for the message
     */
    public boolean matches(String field, String value, Pattern pattern, String expected) {
        if (value != null && !pattern.matcher(value).matches()) {
            reject(field, "Must be " + expected + ".");
            return false;
        }
        return true;
    }

    /** Passes for null; for text that carries the name of one of {@code type}'s constants. */
    public boolean oneOf(String field, String value, Class<? extends Enum<?>> type) {
        if (value == null) {
            return true;
        }
        for (Enum<?> constant : type.getEnumConstants()) {
            if (constant.name().equals(value)) {
                return true;
            }
        }
        reject(field, "Unknown value.");
        return false;
    }

    /** Passes for null; presence is a separate check. */
    public boolean notNegative(String field, Number value) {
        if (value != null && value.longValue() < 0) {
            reject(field, "Must not be negative.");
            return false;
        }
        return true;
    }

    /** Checks a nested type under {@code field}; null is a separate check. */
    public void nested(String field, SelfValidating value) {
        if (value != null) {
            value.validate(at(field));
        }
    }

    /** Checks every element as {@code field[i]}; null elements are rejected. */
    public void each(String field, List<? extends SelfValidating> values) {
        if (values == null) {
            return;
        }
        for (int i = 0; i < values.size(); i++) {
            SelfValidating value = values.get(i);
            if (value == null) {
                reject(field + "[" + i + "]", "Must not be null.");
            } else {
                value.validate(at(field + "[" + i + "]"));
            }
        }
    }

    /** For lists of plain values; passes for a null list. */
    public boolean noNullElements(String field, List<?> values) {
        boolean valid = true;
        if (values != null) {
            for (int i = 0; i < values.size(); i++) {
                if (values.get(i) == null) {
                    reject(field + "[" + i + "]", "Must not be null.");
                    valid = false;
                }
            }
        }
        return valid;
    }

    public List<InvalidField> errors() {
        return List.copyOf(errors);
    }

    public void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw new RequestValidationException(errors);
        }
    }

    private String path(String field) {
        if (prefix.isEmpty()) {
            return field;
        }
        return field.startsWith("[") ? prefix + field : prefix + "." + field;
    }
}
