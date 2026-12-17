/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

class EditConnectorDtoTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData().methodCapabilities("READ");
    private static final MaintainerInputDto COMMUNITY = new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY);

    @Test
    void completeEditIsValid() {
        assertThat(REFERENCE.errorsOf(edit("1.1.0", "https://example.com", List.of()))).isEmpty();
    }

    /** A blank version keeps the stored one. */
    @Test
    void blankVersionIsAccepted() {
        assertThat(REFERENCE.errorsOf(edit("", null, List.of()))).isEmpty();
    }

    @Test
    void malformedVersionAndLinkAreRejected() {
        assertThat(REFERENCE.errorsOf(edit("u", "www.example.com", List.of())))
                .extracting(InvalidField::field).containsExactly("version", "projectHomepage");
    }

    /** A missing list would clear the connector's capabilities. */
    @Test
    void capabilitiesMustBeSent() {
        assertThat(REFERENCE.errorsOf(edit("1.1.0", null, null)))
                .containsExactly(new InvalidField("connectorCapabilities", "Required."));
    }

    @Test
    void emptyEditListsTheRequiredFields() {
        EditConnectorDto empty = new EditConnectorDto(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null);

        assertThat(REFERENCE.errorsOf(empty)).extracting(InvalidField::field).containsExactly(
                "displayName", "maintainer", "license", "gitCloneUrl", "commitTag", "connectorCapabilities");
    }

    private static EditConnectorDto edit(String version, String homepage,
                                         List<IntegrationMethodCapabilityGroupDto> capabilities) {
        return new EditConnectorDto("LDAP", null, COMMUNITY, homepage, null, null, version, "1.0.0", "v1.1.0", null,
                BuildFrameworkType.MAVEN, "com.example.LdapConnector", capabilities,
                ConnectorBundle.LicenseType.APACHE_2, "https://github.com/example/ldap.git");
    }
}
