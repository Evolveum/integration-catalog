/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodCapabilityGroupDto;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerInputDto;
import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;

class CatalogRulesTest {

    /** midPoint versions 10, 11, 12 released in that order; method type 1. */
    private static final FakeReferenceData REFERENCE = new FakeReferenceData()
            .midpointVersions(10, 11, 12)
            .methodTypes(1, 2)
            .methodCapabilities("READ")
            .connectorOnlyCapabilities("SCHEMA");

    private static final MaintainerInputDto COMMUNITY = new MaintainerInputDto(null, null, null, MaintainerType.COMMUNITY);

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "12.34"})
    void revisionIsMajorDotMinor(String revision) {
        assertThat(errorsOf(v -> CatalogRules.revision(v, "revision", revision))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.0.0", "v1.0", "abc", " "})
    void otherRevisionsAreRejected(String revision) {
        assertThat(errorsOf(v -> CatalogRules.revision(v, "revision", revision)))
                .extracting(InvalidField::field).containsExactly("revision");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "2.4", "1.0.0", "1.5.2.0-SNAPSHOT", "1.0+build_7"})
    void connectorVersionStartsWithANumber(String version) {
        assertThat(errorsOf(v -> CatalogRules.connectorVersion(v, "version", version))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"u", "v1.0", "1.0 beta", ".1"})
    void otherConnectorVersionsAreRejected(String version) {
        assertThat(errorsOf(v -> CatalogRules.connectorVersion(v, "version", version)))
                .extracting(InvalidField::field).containsExactly("version");
    }

    @Test
    void connectorVersionOverTheLimitIsRejected() {
        String version = "1" + "0".repeat(CatalogRules.CONNECTOR_VERSION_MAX);
        assertThat(errorsOf(v -> CatalogRules.connectorVersion(v, "version", version)))
                .containsExactly(new InvalidField("version", "At most 64 characters."));
    }

    @Test
    void connectorRangeComparesSegmentByNumber() {
        assertThat(errorsOf(v -> CatalogRules.connectorVersionRange(v, "from", "1.9", "to", "1.10", true))).isEmpty();
    }

    @Test
    void reversedConnectorRangeIsRejected() {
        assertThat(errorsOf(v -> CatalogRules.connectorVersionRange(v, "from", "2.0", "to", "1.5", true)))
                .containsExactly(new InvalidField("to", "Must not be lower than from."));
    }

    /** Only plain dotted numbers are compared, as the forms compare them. */
    @Test
    void connectorRangeWithSuffixesIsNotCompared() {
        assertThat(errorsOf(v -> CatalogRules.connectorVersionRange(v, "from", "2.0-SNAPSHOT", "to", "1.0", true)))
                .isEmpty();
    }

    @Test
    void connectorRangeFromIsRequiredOnlyWhenAskedTo() {
        assertThat(errorsOf(v -> CatalogRules.connectorVersionRange(v, "from", null, "to", "1.0", true)))
                .containsExactly(new InvalidField("from", "Required."));
        assertThat(errorsOf(v -> CatalogRules.connectorVersionRange(v, "from", null, "to", "1.0", false)))
                .isEmpty();
    }

    @Test
    void midpointRangeInReleaseOrderIsAccepted() {
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", 10, "max", 12, true))).isEmpty();
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", 11, "max", 11, true))).isEmpty();
    }

    /** The lead's example: a midPoint version that does not exist, such as "6.55". */
    @Test
    void unknownMidpointVersionIsRejected() {
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", 655, "max", 99, true)))
                .containsExactly(new InvalidField("min", "Unknown midPoint version."),
                        new InvalidField("max", "Unknown midPoint version."));
    }

    @Test
    void reversedMidpointRangeIsRejected() {
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", 12, "max", 10, true)))
                .containsExactly(new InvalidField("max", "Must not be an older midPoint version than min."));
    }

    @Test
    void midpointMinIsRequiredOnlyWhenAskedTo() {
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", null, "max", null, true)))
                .containsExactly(new InvalidField("min", "Required."));
        assertThat(errorsOf(v -> CatalogRules.midpointRange(v, "min", null, "max", 12, false))).isEmpty();
    }

    @Test
    void methodTypesMustBeKnownAndListedOnce() {
        assertThat(errorsOf(v -> CatalogRules.methodTypes(v, "typeIds", List.of(1, 2)))).isEmpty();
        assertThat(errorsOf(v -> CatalogRules.methodTypes(v, "typeIds", List.of(1, 1, 7))))
                .containsExactly(new InvalidField("typeIds[1]", "Listed twice."),
                        new InvalidField("typeIds[2]", "Unknown integration method type."));
    }

    @Test
    void methodTypesMustNotBeEmpty() {
        assertThat(errorsOf(v -> CatalogRules.methodTypes(v, "typeIds", List.of())))
                .containsExactly(new InvalidField("typeIds", "At least one value is required."));
        assertThat(errorsOf(v -> CatalogRules.methodTypes(v, "typeIds", Arrays.asList(1, null))))
                .containsExactly(new InvalidField("typeIds[1]", "Must not be null."));
    }

    @Test
    void connectorObjectClassIsListedOnceIgnoringCase() {
        List<IntegrationMethodCapabilityGroupDto> groups = List.of(
                new IntegrationMethodCapabilityGroupDto("Account", List.of("READ"), false),
                new IntegrationMethodCapabilityGroupDto("account ", List.of("SCHEMA"), false));

        assertThat(errorsOf(v -> CatalogRules.connectorCapabilities(v, "caps", groups)))
                .containsExactly(new InvalidField("caps[1].objectClass", "Listed twice."));
    }

    /** A resource-wide group's object class is only a label, so it may repeat an object's. */
    @Test
    void resourceWideGroupIsNotADuplicate() {
        List<IntegrationMethodCapabilityGroupDto> groups = List.of(
                new IntegrationMethodCapabilityGroupDto("Account", List.of("READ"), false),
                new IntegrationMethodCapabilityGroupDto("Account", List.of("SCHEMA"), true));

        assertThat(errorsOf(v -> CatalogRules.connectorCapabilities(v, "caps", groups))).isEmpty();
    }

    @Test
    void bundleVersionPairIdentifiesTheBuild() {
        assertThat(errorsOf(v -> CatalogRules.buildIdentity(v, "12", "1", null, null))).isEmpty();
    }

    /** Older pipelines send the connector version instead; the other pair then arrives blank. */
    @Test
    void connectorVersionPairIdentifiesTheBuildToo() {
        assertThat(errorsOf(v -> CatalogRules.buildIdentity(v, "", "", "34", "2"))).isEmpty();
    }

    @Test
    void buildWithoutIdentityIsRejected() {
        assertThat(errorsOf(v -> CatalogRules.buildIdentity(v, "", null, " ", null)))
                .extracting(InvalidField::field).containsExactly("connectorBundleVersionId");
    }

    @Test
    void halfAPairIsRejected() {
        assertThat(errorsOf(v -> CatalogRules.buildIdentity(v, "12", null, null, null)))
                .containsExactly(new InvalidField("connectorBundleVersionRevision", "Required."));
    }

    @Test
    void buildIdMustBeANumber() {
        assertThat(errorsOf(v -> CatalogRules.buildIdentity(v, "12; drop", "1", null, null)))
                .containsExactly(new InvalidField("connectorBundleVersionId", "Must be a number."));
    }

    @Test
    void completeNewConnectorIsValid() {
        assertThat(errorsOf(v -> CatalogRules.newConnector(v, newConnector(
                ConnectorBundle.FrameworkType.JAVA_BASED, BuildFrameworkType.MAVEN,
                "https://github.com/Evolveum/connector-ldap.git", "https://github.com/Evolveum/connector-ldap"))))
                .isEmpty();
    }

    @Test
    void emptyNewConnectorListsEveryRequiredField() {
        CatalogRules.NewConnector empty = new CatalogRules.NewConnector(null, null, null, null, null, null,
                null, null, null, null, null, null);

        assertThat(errorsOf(v -> CatalogRules.newConnector(v, empty))).extracting(InvalidField::field)
                .containsExactly("displayName", "version", "license", "framework", "maintainer", "gitCloneUrl",
                        "commitTag");
    }

    @Test
    void javaConnectorNeedsABuildFramework() {
        assertThat(errorsOf(v -> CatalogRules.newConnector(v, newConnector(
                ConnectorBundle.FrameworkType.JAVA_BASED, null, "git@github.com:x/y.git", null))))
                .containsExactly(new InvalidField("buildFramework", "Required."));
    }

    @Test
    void malformedLinksAreRejected() {
        assertThat(errorsOf(v -> CatalogRules.newConnector(v, newConnector(
                ConnectorBundle.FrameworkType.LOW_CODE, null, "https://github.com/x/y", "github.com/x"))))
                .extracting(InvalidField::field).containsExactly("gitCloneUrl", "projectHomepage");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Connector", "com.example.", "com..example.Connector", "com.example.My Connector"})
    void malformedClassNameIsRejected(String className) {
        assertThat(errorsOf(v -> CatalogRules.className(v, "className", className)))
                .extracting(InvalidField::field).containsExactly("className");
    }

    @Test
    void nestedMaintainerIsReportedUnderItsField() {
        MaintainerInputDto noCategory = new MaintainerInputDto(null, null, null, null);
        CatalogRules.NewConnector connector = new CatalogRules.NewConnector("LDAP", "1.0.0",
                ConnectorBundle.LicenseType.APACHE_2, ConnectorBundle.FrameworkType.LOW_CODE, null, noCategory,
                "x.git", "v1", null, null, null, null);

        assertThat(errorsOf(v -> CatalogRules.newConnector(v, connector)))
                .containsExactly(new InvalidField("maintainer.category", "Required."));
    }

    private static CatalogRules.NewConnector newConnector(ConnectorBundle.FrameworkType framework,
                                                          BuildFrameworkType buildFramework, String gitCloneUrl,
                                                          String homepage) {
        return new CatalogRules.NewConnector("LDAP", "1.0.0", ConnectorBundle.LicenseType.APACHE_2, framework,
                buildFramework, COMMUNITY, gitCloneUrl, "v1.0.0", "com.evolveum.polygon.connector.ldap.LdapConnector",
                homepage, null, null);
    }

    private static List<InvalidField> errorsOf(Consumer<RequestValidation> rule) {
        RequestValidation validation = new RequestValidation(REFERENCE);
        rule.accept(validation);
        return validation.errors();
    }
}
