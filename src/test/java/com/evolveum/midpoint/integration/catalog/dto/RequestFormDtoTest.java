/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.CapabilityState;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

/** The request form: every field marked * is required. */
class RequestFormDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .methodTypes(1)
            .methodCapabilities("READ");

    @Test
    void completeRequestIsValid() {
        assertThat(REFERENCE.errorsOf(request("both", "me@example.com", List.of(object("Account"))))).isEmpty();
    }

    @Test
    void emptyRequestListsEveryStarredField() {
        RequestFormDto empty = new RequestFormDto(null, null, null, null, null, null, null, null, null);

        assertThat(REFERENCE.errorsOf(empty)).extracting(InvalidField::field).containsExactly(
                "integrationApplicationName", "description", "integrationNeed", "integrationMethodTypeId",
                "openToCollaborate");
    }

    @Test
    void methodTypeMustExist() {
        RequestFormDto request = new RequestFormDto("Acme HR", null, "HR system", "Sync accounts", 7, null, null,
                false, null);

        assertThat(REFERENCE.errorsOf(request))
                .containsExactly(new InvalidField("integrationMethodTypeId", "Unknown integration method type."));
    }

    @Test
    void deploymentTypeMustBeOneOfTheFormsChoices() {
        assertThat(REFERENCE.errorsOf(request("in-the-cloud", null, null)))
                .extracting(InvalidField::field).containsExactly("deploymentType");
    }

    @Test
    void contactEmailMustLookLikeOne() {
        assertThat(REFERENCE.errorsOf(request(null, "not an e-mail", null)))
                .containsExactly(new InvalidField("contactEmail", "Must be an e-mail address."));
    }

    /** object_class_capabilities.object_name is narrower than a method's object class. */
    @Test
    void objectClassIsLimitedToTheRequestColumn() {
        String objectClass = "o".repeat(RequestFormDto.OBJECT_CLASS_MAX + 1);

        assertThat(REFERENCE.errorsOf(request(null, null, List.of(object(objectClass)))))
                .extracting(InvalidField::field).containsExactly("capabilities[0].objectClass");
    }

    private static RequestFormDto request(String deploymentType, String email,
                                          List<IntegrationMethodObjectCapabilitiesDto> capabilities) {
        return new RequestFormDto("Acme HR", deploymentType, "HR system", "Sync accounts", 1, "2024.1", email,
                true, capabilities);
    }

    private static IntegrationMethodObjectCapabilitiesDto object(String objectClass) {
        return new IntegrationMethodObjectCapabilitiesDto(objectClass,
                List.of(new IntegrationMethodCapabilityStateDto("READ", CapabilityState.YES)));
    }
}
