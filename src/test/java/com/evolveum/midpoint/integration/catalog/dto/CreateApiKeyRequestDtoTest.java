/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.validation.InvalidField;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;

class CreateApiKeyRequestDtoTest {

    @Test
    void nameAndNoExpirationAreEnough() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("My key", null))).isEmpty();
    }

    @Test
    void blankNameIsRejected() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("  ", null)))
                .containsExactly(new InvalidField("name", "Required."));
    }

    @Test
    void nameOverTheLimitIsRejected() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("k".repeat(CreateApiKeyRequestDto.NAME_MAX + 1), null)))
                .extracting(InvalidField::field).containsExactly("name");
    }

    @Test
    void expirationInThePastIsRejected() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("My key", Instant.now().minusSeconds(60))))
                .containsExactly(new InvalidField("expiresAt", "Must be in the future."));
    }

    @Test
    void expirationBeyondTheCapIsRejected() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("My key", Instant.now().plus(400, ChronoUnit.DAYS))))
                .extracting(InvalidField::field).containsExactly("expiresAt");
    }

    @Test
    void expirationWithinTheCapIsAccepted() {
        assertThat(errorsOf(new CreateApiKeyRequestDto("My key", Instant.now().plus(7, ChronoUnit.DAYS)))).isEmpty();
    }

    private static List<InvalidField> errorsOf(CreateApiKeyRequestDto dto) {
        RequestValidation validation = new RequestValidation();
        dto.validate(validation);
        return validation.errors();
    }
}
