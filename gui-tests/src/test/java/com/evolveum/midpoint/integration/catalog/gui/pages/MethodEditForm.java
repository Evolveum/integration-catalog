/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;

/** The "Edit and upgrade" form. */
public final class MethodEditForm {

    private final Ui ui;

    public MethodEditForm(Ui ui) {
        this.ui = ui;
    }

    public void openFromMethodDetail(String expectedVersion) {
        ui.click("method-detail-edit-and-upgrade");
        expectVersion(expectedVersion);
    }

    /** Also waits until the form is loaded. The version is the full one (e.g. 1.1), unlike the badges. */
    public void expectVersion(String version) {
        assertThat(ui.element("edit-method-version")).hasValue(version);
    }

    public void changeLimitations(String limitations) {
        ui.fill("edit-method-limitations", limitations);
    }

    /** The changes in the connector dialog take effect only with Save or Save as new version. */
    public void changeConnectorDescription(String description) {
        ui.click("edit-connector-edit");
        ui.typeMarkdown("edit-connector-description", description);
        confirmConnector();
    }

    /** The new version works with the newest midPoint version on; a new version needs a range. */
    public void changeConnectorVersion(String version) {
        ui.click("edit-connector-edit");
        ui.fill("edit-connector-version", version);
        ui.selectByIndex("edit-connector-midpoint-new-from", 1);
        confirmConnector();
    }

    /**
     * Adds a connector version for the midPoint versions from {@code midpointFrom} on, and caps the
     * version it replaces at {@code previousMidpointTo}.
     */
    public void changeConnectorVersion(String version, String midpointFrom, String previousVersion,
            String previousMidpointTo) {
        ui.click("edit-connector-edit");
        ui.fill("edit-connector-version", version);
        ui.selectByLabel("edit-connector-midpoint-new-from", midpointFrom);
        ui.selectByLabel("edit-connector-midpoint-to-" + previousVersion, previousMidpointTo);
        confirmConnector();
    }

    private void confirmConnector() {
        ui.click("edit-connector-confirm");
        ui.expectHidden("edit-connector-confirm");
    }

    /** Creates the next minor version. */
    public void save() {
        ui.click("edit-save");
        SubmissionSuccessDialog.confirm(ui);
    }

    /** Creates the next major version. */
    public void saveAsNewVersion() {
        ui.click("edit-save-as-new-version");
        SubmissionSuccessDialog.confirm(ui);
    }
}
