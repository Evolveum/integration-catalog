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
     * Upgrades the connector to a version for the midPoint versions from {@code midpointFrom} on. The
     * modal shows only that version's range; the earlier versions keep theirs.
     */
    public void changeConnectorVersion(String version, String midpointFrom) {
        ui.click("edit-connector-edit");
        ui.fill("edit-connector-version", version);
        ui.expectHidden("edit-connector-midpoint-row");
        ui.selectByLabel("edit-connector-midpoint-new-from", midpointFrom);
        confirmConnector();
    }

    /**
     * Stages a new Java connector through "Add new connector"; its own midPoint range starts at
     * {@code currentMidpoint}, shown and locked. It is saved only with the form.
     */
    public void addNewConnector(String name, String version, String className, String currentMidpoint) {
        ui.click("edit-add-connector");
        ui.click("add-connector-type-java");
        ui.click("add-connector-type-continue");
        ui.fill("add-connector-name", name);
        ui.fill("add-connector-version", version);
        ui.expectDisabled("add-connector-midpoint-from");
        assertThat(ui.element("add-connector-midpoint-from")).containsText(currentMidpoint);
        ui.pickFirstOption("add-connector-maintainer", "maintainer-option");
        ui.pickFirstOption("add-connector-license", "license-option");
        ui.check("add-connector-build-maven");
        ui.fill("add-connector-git-clone-url", "https://github.com/Evolveum/connector-ldap.git");
        ui.fill("add-connector-commit", "35e32b6");
        ui.fill("add-connector-class-name", className);
        ui.click("add-connector-save");
        ui.expectVisible("edit-add-connector");
    }

    /** The method's range ending at {@code midpointTo} leaves out the connector named; the form says so. */
    public void expectMidpointRangeRefusedFor(String midpointTo, String connectorName) {
        ui.selectByLabel("edit-method-midpoint-to", midpointTo);
        assertThat(ui.element("edit-midpoint-connector-mismatch")).containsText(connectorName);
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
