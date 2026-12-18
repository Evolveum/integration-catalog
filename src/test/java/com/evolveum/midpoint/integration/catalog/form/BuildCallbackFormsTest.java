/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.dto.TriggerBuildForm;
import com.evolveum.midpoint.integration.catalog.dto.VerifyBundleInformationForm;
import com.evolveum.midpoint.integration.catalog.object.CapabilityType;
import com.evolveum.midpoint.integration.catalog.validation.FakeReferenceData;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;

/**
 * What the connector build pipeline (connector-build-with-dynamic-image-pipeline) sends back, and
 * what starts a build. The pipeline sends a parameter it was not given as an empty string.
 */
class BuildCallbackFormsTest {

    private static final FakeReferenceData REFERENCE = new FakeReferenceData();

    @Test
    void successfulBuildIsValid() {
        assertThat(REFERENCE.errorsOf(continueForm())).isEmpty();
    }

    @Test
    void severalConnectorClassesAreCommaSeparated() {
        ContinueForm form = continueForm();
        form.setConnectorClass("com.example.LdapConnector, com.example.AdConnector");
        assertThat(REFERENCE.errorsOf(form)).isEmpty();

        form.setConnectorClass("com.example.LdapConnector,AdConnector");
        assertThat(REFERENCE.errorsOf(form)).extracting(InvalidField::field).containsExactly("connectorClass[1]");
    }

    @Test
    void downloadLinkIsRequiredUnlessTheArtifactHasNone() {
        ContinueForm form = continueForm();
        form.setDownloadLink("");
        assertThat(REFERENCE.errorsOf(form)).containsExactly(new InvalidField("downloadLink", "Required."));

        form.setArtifactUrlless(true);
        assertThat(REFERENCE.errorsOf(form)).isEmpty();
    }

    @Test
    void nullCapabilityIsRejected() {
        ContinueForm form = continueForm();
        form.setCapability(Arrays.asList(CapabilityType.READ, null));

        assertThat(REFERENCE.errorsOf(form)).containsExactly(new InvalidField("capability[1]", "Must not be null."));
    }

    @Test
    void emptySuccessListsWhatIsMissing() {
        assertThat(REFERENCE.errorsOf(new ContinueForm())).extracting(InvalidField::field).containsExactly(
                "connectorBundle", "integrationMethodRevision", "downloadLink", "connectorBundleVersionId");
    }

    @Test
    void failureNeedsOnlyTheBuildItIsAbout() {
        FailForm form = new FailForm();
        form.setErrorMessage("Compilation failed");
        form.setIntegrationMethodRevision("1.0");
        form.setConnectorBundleVersionId("12");
        form.setConnectorBundleVersionRevision("1");
        assertThat(REFERENCE.errorsOf(form)).isEmpty();

        form.setIntegrationMethodRevision("latest");
        assertThat(REFERENCE.errorsOf(form)).extracting(InvalidField::field)
                .containsExactly("integrationMethodRevision");
    }

    @Test
    void verifyNeedsBundleVersionAndClass() {
        VerifyBundleInformationForm form = new VerifyBundleInformationForm();
        form.setIntegrationMethodRevision("1.0");
        form.setConnectorVersionId("34");
        form.setConnectorVersionRevision("2");
        assertThat(REFERENCE.errorsOf(form)).extracting(InvalidField::field)
                .containsExactly("bundleName", "version", "className");

        form.setBundleName("connector-ldap");
        form.setVersion("1.0.0");
        form.setClassName("com.example.LdapConnector");
        assertThat(REFERENCE.errorsOf(form)).isEmpty();
    }

    @Test
    void triggerNeedsANumericConnectorVersionId() {
        TriggerBuildForm form = new TriggerBuildForm();
        form.setIntegrationMethodRevision("1.0");
        form.setConnectorVersionId("abc");
        form.setConnectorVersionRevision("1");

        assertThat(REFERENCE.errorsOf(form))
                .containsExactly(new InvalidField("connectorVersionId", "Must be a number."));
    }

    private static ContinueForm continueForm() {
        ContinueForm form = new ContinueForm();
        form.setConnectorBundle("connector-ldap");
        form.setConnectorVersion("1.0.0");
        form.setIntegrationMethodRevision("1.0");
        form.setDownloadLink("https://nexus.example.com/connector-ldap-1.0.0.jar");
        form.setConnectorClass("com.example.LdapConnector");
        form.setCapability(Arrays.asList(CapabilityType.READ, CapabilityType.SCHEMA));
        form.setConnectorBundleVersionId("12");
        form.setConnectorBundleVersionRevision("1");
        form.setConnectorVersionId("");
        form.setConnectorVersionRevision("");
        return form;
    }
}
