/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui;

import com.evolveum.midpoint.integration.catalog.gui.framework.AbstractGuiTest;
import com.evolveum.midpoint.integration.catalog.gui.pages.ApplicationDetail;
import com.evolveum.midpoint.integration.catalog.gui.pages.ApprovalQueue;
import com.evolveum.midpoint.integration.catalog.gui.pages.Header;
import com.evolveum.midpoint.integration.catalog.gui.pages.MethodDetail;
import com.evolveum.midpoint.integration.catalog.gui.pages.MethodEditForm;
import com.evolveum.midpoint.integration.catalog.gui.pages.PublishWizard;
import com.microsoft.playwright.Locator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every connector version has its own midPoint range; a download is built for one midPoint version. A connector published with a method takes the
 * method's range; a newer version added in the edit works only with newer midPoint versions (the edit
 * shows only the linked version's range), and the filter on the application page then shows each
 * midPoint version the connector version that works with it. A connector without a version for the
 * midPoint versions a new method states cannot be picked for it. A filter on midPoint versions narrows
 * the download's choice to them, on the application page and on its methods' pages. A connector added in the edit form
 * starts at the current midPoint version. Expects 4.10 to be the current midPoint version, as the seed has it.
 */
class ConnectorMidpointVersionFlowTest extends AbstractGuiTest {

    private static final String CONNECTOR_CLASS = "com.evolveum.e2e.E2eMidpointConnector";

    private static final String CURRENT_MIDPOINT = "4.10";

    private final long runId = System.currentTimeMillis();
    private final String applicationName = "e2e_" + runId + "_midpoint_app";
    private final String methodName = "e2e_" + runId + "_midpoint_method";
    private final String refusedMethodName = "e2e_" + runId + "_refused_method";
    private final String connectorName = "e2e_" + runId + "_midpoint_connector";
    private final String addedConnectorName = "e2e_" + runId + "_added_connector";

    @Test
    void connectorVersionsCarryTheirOwnMidpointRange() {
        Header header = new Header(page);
        PublishWizard wizard = new PublishWizard(ui);
        ApprovalQueue queue = new ApprovalQueue(ui, SUPPORT_PORTAL);
        ApplicationDetail application = new ApplicationDetail(page);
        MethodEditForm editForm = new MethodEditForm(ui);

        header.signIn(SUPERUSER);

        // The method supports midPoint 4.8 and newer, and so does its new connector.
        wizard.open();
        wizard.defineNewApplication(applicationName);
        wizard.selectFirstMethodType();
        wizard.defineMethod(methodName);
        wizard.selectJavaConnector();
        wizard.defineConnector(connectorName, "1.0.0", CONNECTOR_CLASS);
        wizard.setCompatibility("1.0.0", "4.8", CURRENT_MIDPOINT);
        wizard.submit();

        header.openApprovalQueue();
        Locator row = queue.findAwaitingRow(methodName, "v1");
        String applicationUrl = queue.applicationUrl(row);
        queue.startReview(row);
        queue.approve(row, buildInfo("1.0.0"));
        openPublishedVersion(application, applicationUrl, "v1").expectConnectorMidpointRange("4.8 or newer");

        // 2.0.0 works only from midPoint 4.11 on; 1.0.0 keeps its 4.8 and newer.
        openPublishedVersion(application, applicationUrl, "v1");
        editForm.openFromMethodDetail("1.0");
        editForm.changeConnectorVersion("2.0.0", "4.11");
        editForm.saveAsNewVersion();
        header.openApprovalQueue();
        row = queue.findAwaitingRow(methodName, "v2");
        queue.startReview(row);
        queue.approve(row, buildInfo("2.0.0"));
        MethodDetail v2 = openPublishedVersion(application, applicationUrl, "v2");
        v2.expectConnectorMidpointRange("4.11 or newer");

        // The download asks for the midPoint version, the current one preselected, among the ones the
        // method runs on, and the bundle carries the connector version that works with it.
        v2.expectDownloadMidpointOptions(CURRENT_MIDPOINT + " (current)", "4.11", CURRENT_MIDPOINT + " (current)", "4.9", "4.8");
        assertEquals(List.of("1.0.0"), v2.download("4.8").connectorVersions());
        assertEquals(List.of("2.0.0"), v2.download("4.11").connectorVersions());

        // Filtered by a midPoint version, the methods list the newest connector version that works with it.
        application.open(applicationUrl);
        application.toggleMidpointFilter("4.10");
        application.expectConnectorShown(CONNECTOR_CLASS + " v1.0.0");
        application.expectConnectorNotShown(CONNECTOR_CLASS + " v2.0.0");
        application.toggleMidpointFilter("4.10");
        application.toggleMidpointFilter("4.11");
        application.expectConnectorShown(CONNECTOR_CLASS + " v2.0.0");
        application.expectConnectorNotShown(CONNECTOR_CLASS + " v1.0.0");

        // The filter decides the download's midPoint version: one filtered version downloads without
        // asking, several leave the picker only those.
        assertEquals(List.of("2.0.0"), application.downloadWithoutPicker("v2").connectorVersions());
        application.toggleMidpointFilter("4.8");
        application.expectDownloadMidpointOptions("v2", "4.11", "4.11", "4.8");
        // The method's own page downloads by the application's filter too.
        openPublishedVersion(application, applicationUrl, "v2").expectDownloadMidpointOptions("4.11", "4.11", "4.8");

        // No version of the connector works with midPoint 4.2 - 4.3, so a method stating that range
        // cannot use it. Nothing is submitted.
        page.navigate("/applications");
        wizard.open();
        wizard.selectExistingApplication(applicationName);
        wizard.selectFirstMethodType();
        wizard.defineMethod(refusedMethodName);
        wizard.selectExistingConnector(connectorName);
        wizard.expectMidpointRangeRefusedForConnector("1.0.0", "4.2", "4.3");

        // A connector added in the edit form starts at the current midPoint version, so ending the
        // method before it leaves the new connector out. Nothing is saved.
        openPublishedVersion(application, applicationUrl, "v2");
        editForm.openFromMethodDetail("2.0");
        editForm.addNewConnector(addedConnectorName, "3.0.0", CONNECTOR_CLASS + "Added", CURRENT_MIDPOINT);
        editForm.expectMidpointRangeRefusedFor("4.9", addedConnectorName);
    }

    private ApprovalQueue.ManualBuildInfo buildInfo(String connectorVersion) {
        return new ApprovalQueue.ManualBuildInfo("e2e-" + runId + "-midpoint-bundle", connectorVersion, CONNECTOR_CLASS,
                "https://example.com/e2e-" + runId + "-midpoint-" + connectorVersion + ".jar");
    }

    private MethodDetail openPublishedVersion(ApplicationDetail application, String applicationUrl, String versionBadge) {
        application.open(applicationUrl);
        application.openPublishedVersionDetails(versionBadge);
        return new MethodDetail(ui);
    }
}
