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
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

class EditIntegrationMethodDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .midpointVersions(10, 11)
            .methodTypes(1)
            .methodCapabilities("READ");
    private static final MaintainerInputDto COMMUNITY = new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY);

    @Test
    void completeEditIsValid() {
        assertThat(REFERENCE.errorsOf(edit(List.of(object("Account")), 10, 11))).isEmpty();
    }

    /** A method may state no objects at all, but the list must be sent. */
    @Test
    void capabilitiesMayBeEmptyButNotMissing() {
        assertThat(REFERENCE.errorsOf(edit(List.of(), 10, null))).isEmpty();
        assertThat(REFERENCE.errorsOf(edit(null, 10, null)))
                .containsExactly(new InvalidField("capabilities", "Required."));
    }

    @Test
    void objectStatedTwiceIsRejected() {
        assertThat(REFERENCE.errorsOf(edit(List.of(object("Account"), object("ACCOUNT")), 10, null)))
                .containsExactly(new InvalidField("capabilities[1].objectClass", "Listed twice."));
    }

    @Test
    void midpointRangeIsChecked() {
        assertThat(REFERENCE.errorsOf(edit(List.of(), 11, 10)))
                .extracting(InvalidField::field).containsExactly("midpointMaxVersion");
    }

    @Test
    void emptyEditListsTheRequiredFields() {
        EditIntegrationMethodDto empty = new EditIntegrationMethodDto(null, null, null, null, null, null, null, null,
                null, null, null, null);

        assertThat(REFERENCE.errorsOf(empty)).extracting(InvalidField::field).containsExactly(
                "displayName", "typeIds", "capabilities", "minorBump", "midpointMinVersion", "maintainer");
    }

    private static EditIntegrationMethodDto edit(List<IntegrationMethodObjectCapabilitiesDto> capabilities,
                                                 Integer midpointMin, Integer midpointMax) {
        return new EditIntegrationMethodDto("Acme HR via LDAP", null, null, null, List.of(1), capabilities, true,
                midpointMin, midpointMax, null, null, COMMUNITY);
    }

    private static IntegrationMethodObjectCapabilitiesDto object(String objectClass) {
        return new IntegrationMethodObjectCapabilitiesDto(objectClass,
                List.of(new IntegrationMethodCapabilityStateDto("READ", CapabilityState.YES)));
    }
}
