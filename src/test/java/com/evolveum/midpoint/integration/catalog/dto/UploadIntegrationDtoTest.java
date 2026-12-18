/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.CapabilityState;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

/** The publish wizard's request, with the application, method and connector inside it. */
class UploadIntegrationDtoTest {

    private static final UUID EXISTING_APP = UUID.randomUUID();
    private static final MaintainerInputDto COMMUNITY = new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY);

    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .midpointVersions(10, 11)
            .methodTypes(1)
            .methodCapabilities("READ")
            .connectorOnlyCapabilities("SCHEMA")
            .applications(EXISTING_APP);

    private static final PublishApplicationDto NEW_APP = new PublishApplicationDto(null, "Acme HR", "HR system",
            List.of("SK"), List.of(new ApplicationTagInputDto("cloud-based", "DEPLOYMENT")));

    private static final UploadIntegrationMethodDto METHOD = new UploadIntegrationMethodDto("Acme HR via LDAP",
            "Reads accounts", null, null, COMMUNITY, List.of(1), 10, 11, null, null);

    private static final UploadConnectorDto NEW_CONNECTOR = new UploadConnectorDto("LDAP",
            ConnectorBundle.FrameworkType.JAVA_BASED, "1.0.0", ConnectorBundle.LicenseType.APACHE_2,
            BuildFrameworkType.MAVEN, null, COMMUNITY, "https://example.com", null,
            "https://github.com/example/ldap.git", "com.example.LdapConnector", null, "v1.0.0", null, null,
            "1.0.0", null);

    private static final List<IntegrationMethodObjectCapabilitiesDto> METHOD_CAPABILITIES = List.of(
            new IntegrationMethodObjectCapabilitiesDto("Account",
                    List.of(new IntegrationMethodCapabilityStateDto("READ", CapabilityState.YES))));

    private static final List<IntegrationMethodCapabilityGroupDto> CONNECTOR_CAPABILITIES = List.of(
            new IntegrationMethodCapabilityGroupDto("Account", List.of("READ", "SCHEMA"), false));

    @Test
    void completePublishIsValid() {
        assertThat(REFERENCE.errorsOf(publish(NEW_APP, METHOD, NEW_CONNECTOR))).isEmpty();
    }

    @Test
    void emptyPublishNamesTheThreeParts() {
        assertThat(REFERENCE.errorsOf(new UploadIntegrationDto(null, null, null, null, null)))
                .extracting(InvalidField::field)
                .containsExactly("application", "integrationMethod", "connector");
    }

    @Test
    void errorsOfNestedPartsCarryTheirPath() {
        UploadIntegrationMethodDto method = new UploadIntegrationMethodDto(" ", null, null, null, COMMUNITY,
                List.of(7), 99, null, null, null);

        assertThat(REFERENCE.errorsOf(publish(NEW_APP, method, NEW_CONNECTOR))).containsExactly(
                new InvalidField("integrationMethod.displayName", "Required."),
                new InvalidField("integrationMethod.typeIds[0]", "Unknown integration method type."),
                new InvalidField("integrationMethod.midpointMinVersion", "Unknown midPoint version."));
    }

    @Test
    void existingApplicationMustExist() {
        PublishApplicationDto unknown = new PublishApplicationDto(UUID.randomUUID(), null, null, null, null);

        assertThat(REFERENCE.errorsOf(publish(unknown, METHOD, NEW_CONNECTOR)))
                .containsExactly(new InvalidField("application.id", "Unknown application."));
    }

    /** Name and description of an existing application are not changed by a publish. */
    @Test
    void existingApplicationNeedsNoName() {
        PublishApplicationDto existing = new PublishApplicationDto(EXISTING_APP, null, null, null, null);

        assertThat(REFERENCE.errorsOf(publish(existing, METHOD, NEW_CONNECTOR))).isEmpty();
    }

    @Test
    void deploymentTagMustBeOneOfTheFormsChoices() {
        PublishApplicationDto app = NEW_APP.withTags(List.of(
                new ApplicationTagInputDto("in-the-cloud", "DEPLOYMENT"),
                new ApplicationTagInputDto("x", "NO_SUCH_TYPE")));

        assertThat(REFERENCE.errorsOf(publish(app, METHOD, NEW_CONNECTOR))).extracting(InvalidField::field)
                .containsExactly("application.tags[0].name", "application.tags[1].tagType");
    }

    @Test
    void methodWithoutMaintainerFallsBackOnTheConnectors() {
        UploadIntegrationMethodDto noMaintainer = new UploadIntegrationMethodDto("Acme HR via LDAP", null, null,
                null, null, List.of(1), 10, null, null, null);

        assertThat(REFERENCE.errorsOf(publish(NEW_APP, noMaintainer, NEW_CONNECTOR))).isEmpty();
    }

    @Test
    void someMaintainerIsRequired() {
        UploadIntegrationMethodDto noMaintainer = new UploadIntegrationMethodDto("Acme HR via LDAP", null, null,
                null, null, List.of(1), 10, null, null, null);
        UploadConnectorDto linked = linkedConnector(null);

        assertThat(REFERENCE.errorsOf(publish(NEW_APP, noMaintainer, linked)))
                .extracting(InvalidField::field).containsExactly("integrationMethod.maintainer");
    }

    /** A connector already in the catalog keeps its own data, so only the link is checked. */
    @Test
    void linkedConnectorNeedsOnlyItsVersionRange() {
        UploadIntegrationDto request = new UploadIntegrationDto(NEW_APP, METHOD, linkedConnector(COMMUNITY),
                METHOD_CAPABILITIES, null);

        assertThat(REFERENCE.errorsOf(request)).isEmpty();
    }

    @Test
    void newConnectorIsCheckedInFull() {
        UploadConnectorDto connector = new UploadConnectorDto("LDAP", null, "latest", null, null, null, COMMUNITY,
                null, "jira", null, null, null, null, null, null, "1.0.0", null);

        assertThat(REFERENCE.errorsOf(publish(NEW_APP, METHOD, connector))).extracting(InvalidField::field)
                .containsExactly("connector.version", "connector.license", "connector.framework",
                        "connector.gitCloneUrl", "connector.commitTag", "connector.ticketingSystemLink");
    }

    @Test
    void connectorCapabilityMustExist() {
        UploadIntegrationDto request = new UploadIntegrationDto(NEW_APP, METHOD, NEW_CONNECTOR, METHOD_CAPABILITIES,
                List.of(new IntegrationMethodCapabilityGroupDto("Account", List.of("FLY"), false)));

        assertThat(REFERENCE.errorsOf(request))
                .containsExactly(new InvalidField("connectorCapabilities[0].capabilityNames[0]", "Unknown capability."));
    }

    /** Connector-only capabilities such as SCHEMA cannot be stated for a method. */
    @Test
    void methodCapabilityMustBeOfferedForMethods() {
        UploadIntegrationDto request = new UploadIntegrationDto(NEW_APP, METHOD, NEW_CONNECTOR,
                List.of(new IntegrationMethodObjectCapabilitiesDto("Account", List.of(
                        new IntegrationMethodCapabilityStateDto("READ", CapabilityState.YES),
                        new IntegrationMethodCapabilityStateDto("SCHEMA", CapabilityState.NO)))),
                CONNECTOR_CAPABILITIES);

        assertThat(REFERENCE.errorsOf(request)).containsExactly(
                new InvalidField("integrationMethodCapabilities[0].capabilities[1].name", "Unknown capability."));
    }

    private static UploadIntegrationDto publish(PublishApplicationDto app, UploadIntegrationMethodDto method,
                                                UploadConnectorDto connector) {
        return new UploadIntegrationDto(app, method, connector, METHOD_CAPABILITIES, CONNECTOR_CAPABILITIES);
    }

    private static UploadConnectorDto linkedConnector(MaintainerInputDto maintainer) {
        return new UploadConnectorDto(null, null, null, null, null, null, maintainer, null, null, null, null, null,
                null, null, 5, "1.0", "2.0");
    }
}
