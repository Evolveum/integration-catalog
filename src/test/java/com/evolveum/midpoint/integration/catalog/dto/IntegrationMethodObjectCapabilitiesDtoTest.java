/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.CapabilityState;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrationMethodObjectCapabilitiesDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .methodCapabilities("CAP_0", "CAP_1", "CAP_2")
            .connectorOnlyCapabilities("CONNECTOR_ONLY")
            .methodTypes(1)
            .midpointVersions(10);

    private static IntegrationMethodObjectCapabilitiesDto object(String objectClass, CapabilityState... states) {
        List<IntegrationMethodCapabilityStateDto> capabilities = IntStream.range(0, states.length)
                .mapToObj(i -> new IntegrationMethodCapabilityStateDto("CAP_" + i, states[i]))
                .toList();
        return new IntegrationMethodObjectCapabilitiesDto(objectClass, capabilities);
    }

    @Test
    void objectWithOneYesIsValid() {
        assertThat(errorsOf(object("Account", CapabilityState.NO, CapabilityState.YES, CapabilityState.UNKNOWN)))
                .isEmpty();
    }

    @Test
    void objectWithoutYesIsRejected() {
        assertThat(errorsOf(object("Account", CapabilityState.NO, CapabilityState.UNKNOWN)))
                .containsExactly(new InvalidField("capabilities", "At least one capability must be marked YES."));
    }

    @Test
    void objectWithoutCapabilitiesIsRejected() {
        assertThat(errorsOf(new IntegrationMethodObjectCapabilitiesDto("Account", null)))
                .extracting(InvalidField::field).containsExactly("capabilities");
    }

    /** The picker drops unnamed objects before sending, so one arriving is an error. */
    @Test
    void unnamedObjectIsRejected() {
        assertThat(errorsOf(object("  ", CapabilityState.YES)))
                .containsExactly(new InvalidField("objectClass", "Required."));
    }

    @Test
    void capabilityNotOfferedForMethodsIsRejected() {
        IntegrationMethodObjectCapabilitiesDto dto = new IntegrationMethodObjectCapabilitiesDto("Account", List.of(
                new IntegrationMethodCapabilityStateDto("CAP_0", CapabilityState.YES),
                new IntegrationMethodCapabilityStateDto("CONNECTOR_ONLY", CapabilityState.YES),
                new IntegrationMethodCapabilityStateDto("6.55", CapabilityState.YES)));

        assertThat(errorsOf(dto)).containsExactly(
                new InvalidField("capabilities[1].name", "Unknown capability."),
                new InvalidField("capabilities[2].name", "Unknown capability."));
    }

    @Test
    void capabilityListedTwiceIsRejected() {
        IntegrationMethodObjectCapabilitiesDto dto = new IntegrationMethodObjectCapabilitiesDto("Account", List.of(
                new IntegrationMethodCapabilityStateDto("CAP_0", CapabilityState.YES),
                new IntegrationMethodCapabilityStateDto("CAP_0", CapabilityState.NO)));

        assertThat(errorsOf(dto)).containsExactly(new InvalidField("capabilities[1].name", "Listed twice."));
    }

    @Test
    void editRequestValidatesEachObjectAndNamesItsPath() {
        EditIntegrationMethodDto edit = new EditIntegrationMethodDto("Method", null, null, null, List.of(1),
                List.of(object("Account", CapabilityState.YES), object("Group", CapabilityState.NO)),
                false, 10, null, null, null, new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY));

        assertThat(errorsOf(edit)).containsExactly(
                new InvalidField("capabilities[1].capabilities", "At least one capability must be marked YES."));
    }

    @Test
    void editRequestRejectsTheSameObjectTwice() {
        EditIntegrationMethodDto edit = new EditIntegrationMethodDto("Method", null, null, null, List.of(1),
                List.of(object("Account", CapabilityState.YES), object("account", CapabilityState.YES)),
                false, 10, null, null, null, new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY));

        assertThat(errorsOf(edit)).containsExactly(new InvalidField("capabilities[1].objectClass", "Listed twice."));
    }

    private static List<InvalidField> errorsOf(ValidatedRequest request) {
        RequestValidation validation = new RequestValidation(REFERENCE);
        request.validate(validation);
        return validation.errors();
    }
}
