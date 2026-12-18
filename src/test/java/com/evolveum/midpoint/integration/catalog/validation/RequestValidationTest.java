/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Checks report under the right path, every problem is collected, and a valid request passes.
 */
class RequestValidationTest {

    private final RequestValidation validation = new RequestValidation();

    @Test
    void requiredRejectsNullAndBlank() {
        assertThat(validation.required("a", null)).isFalse();
        assertThat(validation.required("b", "  ")).isFalse();
        assertThat(validation.required("c", "x")).isTrue();
        assertThat(validation.required("d", 0)).isTrue();

        assertThat(validation.errors()).extracting(InvalidField::field).containsExactly("a", "b");
    }

    @Test
    void lengthAndPatternChecksLeavePresenceToRequired() {
        assertThat(validation.maxLength("name", null, 3)).isTrue();
        assertThat(validation.matches("name", null, Pattern.compile("\\d+"), "a number")).isTrue();

        assertThat(validation.errors()).isEmpty();
    }

    @Test
    void reportsLengthAndPatternWithTheLimit() {
        validation.maxLength("name", "abcd", 3);
        validation.matches("revision", "x", Pattern.compile("\\d+\\.\\d+"), "like 1.0");

        assertThat(validation.errors()).containsExactly(
                new InvalidField("name", "At most 3 characters."),
                new InvalidField("revision", "Must be like 1.0."));
    }

    @Test
    void nestedAndListElementsGetTheirPath() {
        ValidatedRequest child = v -> v.required("name", null);

        validation.nested("application", child);
        validation.each("tags", Arrays.asList(child, null));

        assertThat(validation.errors()).extracting(InvalidField::field)
                .containsExactly("application.name", "tags[0].name", "tags[1]");
    }

    @Test
    void deeperViewsJoinTheirPaths() {
        validation.at("integrationMethod").at("maintainer").reject("category", "Required.");
        validation.at("typeIds").reject("[2]", "Unknown method type.");

        assertThat(validation.errors()).extracting(InvalidField::field)
                .containsExactly("integrationMethod.maintainer.category", "typeIds[2]");
    }

    @Test
    void nullListElementsAreRejected() {
        assertThat(validation.noNullElements("typeIds", Arrays.asList(1, null, 3))).isFalse();
        assertThat(validation.noNullElements("other", null)).isTrue();

        assertThat(validation.errors()).containsExactly(new InvalidField("typeIds[1]", "Must not be null."));
    }

    @Test
    void requiredNonEmptyRejectsNullAndEmptyLists() {
        validation.requiredNonEmpty("a", null);
        validation.requiredNonEmpty("b", List.of());
        validation.requiredNonEmpty("c", List.of(1));

        assertThat(validation.errors()).extracting(InvalidField::field).containsExactly("a", "b");
    }

    @Test
    void throwsWithEveryCollectedError() {
        validation.reject("a", "Required.");
        validation.reject("b", "Required.");

        assertThatThrownBy(validation::throwIfInvalid)
                .isInstanceOfSatisfying(RequestValidationException.class,
                        e -> assertThat(e.getErrors()).hasSize(2));
    }

    @Test
    void validRequestDoesNotThrow() {
        validation.required("a", "x");

        validation.throwIfInvalid();
    }
}
