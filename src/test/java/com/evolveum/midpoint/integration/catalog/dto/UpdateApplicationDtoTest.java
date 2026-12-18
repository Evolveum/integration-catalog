/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

class UpdateApplicationDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData();

    /** Null keeps the current value. */
    @Test
    void nothingToChangeIsValid() {
        assertThat(REFERENCE.errorsOf(new UpdateApplicationDto(null, null))).isEmpty();
    }

    @Test
    void nameShorterThanTheFormsMinimumIsRejected() {
        assertThat(REFERENCE.errorsOf(new UpdateApplicationDto(" ab ", null)))
                .containsExactly(new InvalidField("displayName", "At least 3 characters."));
        assertThat(REFERENCE.errorsOf(new UpdateApplicationDto("abc", null))).isEmpty();
    }
}
