/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

class MaintainerInputDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .maintainers(4L)
            .organizations("Evolveum");

    @Test
    void userNeedsAUsername() {
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, "u3", null, MaintainerType.USER))).isEmpty();
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, " ", null, MaintainerType.USER)))
                .containsExactly(new InvalidField("username", "Required."));
    }

    @Test
    void organizationMustExist() {
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, null, "Evolveum", MaintainerType.ORG))).isEmpty();
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, null, "Acme", MaintainerType.ORG)))
                .containsExactly(new InvalidField("organizationName", "Unknown organization."));
    }

    @Test
    void evolveumAndCommunityNeedNothingElse() {
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, null, null, MaintainerType.EVOLVEUM))).isEmpty();
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY))).isEmpty();
    }

    @Test
    void categoryIsRequired() {
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, "u3", null, null)))
                .containsExactly(new InvalidField("category", "Required."));
    }

    @Test
    void givenIdMustExist() {
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(4L, "u3", null, MaintainerType.USER))).isEmpty();
        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(99L, "u3", null, MaintainerType.USER)))
                .containsExactly(new InvalidField("id", "Unknown maintainer."));
    }

    @Test
    void usernameOverTheLimitIsRejected() {
        String username = "u".repeat(MaintainerInputDto.USERNAME_MAX + 1);

        assertThat(REFERENCE.errorsOf(new MaintainerInputDto(null, username, null, MaintainerType.USER)))
                .extracting(InvalidField::field).containsExactly("username");
    }
}
