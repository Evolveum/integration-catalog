/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

class AddConnectorDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .midpointVersions(10, 11)
            .methodCapabilities("READ");
    private static final MaintainerInputDto COMMUNITY = new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY);

    /** A linked connector keeps its own data: only the link is read. */
    @Test
    void linkingAnExistingConnectorNeedsNothingMore() {
        assertThat(REFERENCE.errorsOf(linked(10, 11, "1.0", null))).isEmpty();
    }

    @Test
    void linkRangesAreChecked() {
        assertThat(REFERENCE.errorsOf(linked(11, 10, "2.0", "1.0"))).extracting(InvalidField::field)
                .containsExactly("midpointMaxVersion", "connectorVersionTo");
    }

    @Test
    void newConnectorIsCheckedInFull() {
        AddConnectorDto request = new AddConnectorDto(null, "LDAP", null, COMMUNITY,
                ConnectorBundle.FrameworkType.LOW_CODE, ConnectorBundle.LicenseType.MIT, null,
                "https://github.com/example/ldap.git", null, null, null, null, "1.0.0", "v1.0.0", null, null, null,
                null, List.of(new IntegrationMethodCapabilityGroupDto("Account", List.of("READ"), false)));

        assertThat(REFERENCE.errorsOf(request)).isEmpty();
        assertThat(REFERENCE.errorsOf(new AddConnectorDto(null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null)))
                .extracting(InvalidField::field).containsExactly("displayName", "version", "license", "framework",
                        "maintainer", "gitCloneUrl", "commitTag");
    }

    private static AddConnectorDto linked(Integer midpointMin, Integer midpointMax, String from, String to) {
        return new AddConnectorDto(5, null, null, null, null, null, null, null, null, null, null, null, null, null,
                midpointMin, midpointMax, from, to, null);
    }
}
