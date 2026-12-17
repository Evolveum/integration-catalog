/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * A request body is validated as soon as it is read; anything that is not a ValidatedRequest
 * passes untouched.
 */
class RequestValidationAdviceTest {

    private final RequestValidationAdvice advice = new RequestValidationAdvice(new FakeReferenceData());

    @Test
    void invalidBodyIsRejectedWithItsErrors() {
        ValidatedRequest body = v -> v.required("name", null);

        assertThatThrownBy(() -> read(body))
                .isInstanceOfSatisfying(RequestValidationException.class,
                        e -> assertThat(e.getErrors()).containsExactly(new InvalidField("name", "Required.")));
    }

    @Test
    void validBodyIsPassedOn() {
        ValidatedRequest body = v -> v.required("name", "x");

        assertThat(read(body)).isSameAs(body);
    }

    @Test
    void otherBodiesArePassedOn() {
        assertThat(read("plain")).isEqualTo("plain");
    }

    private Object read(Object body) {
        return advice.afterBodyRead(body, null, null, Object.class, null);
    }
}
