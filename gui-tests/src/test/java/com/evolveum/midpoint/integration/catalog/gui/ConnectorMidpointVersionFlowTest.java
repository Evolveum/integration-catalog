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

/**
 * Every connector version has its own midPoint range. A new connector starts with the method's; a
 * newer version added in the edit works only with newer midPoint versions, and the filter on the
 * application page then shows each midPoint version the connector version that works with it. A
 * connector without a version for the midPoint versions a new method states cannot be picked for it.
 */
class ConnectorMidpointVersionFlowTest extends AbstractGuiTest {

    private static final String CONNECTOR_CLASS = "com.evolveum.e2e.E2eMidpointConnector";

    private final long runId = System.currentTimeMillis();
    private final String applicationName = "e2e_" + runId + "_midpoint_app";
    private final String methodName = "e2e_" + runId + "_midpoint_method";
    private final String refusedMethodName = "e2e_" + runId + "_refused_method";
    private final String connectorName = "e2e_" + runId + "_midpoint_connector";

    @Test
    void connectorVersionsCarryTheirOwnMidpointRange() {
        Header header = new Header(page);
        PublishWizard wizard = new PublishWizard(ui);
        ApprovalQueue queue = new ApprovalQueue(ui, SUPPORT_PORTAL);
        ApplicationDetail application = new ApplicationDetail(page);
        MethodEditForm editForm = new MethodEditForm(ui);

        header.signIn(SUPERUSER);

        // A new connector takes the method's range: midPoint 4.8 and newer.
        wizard.open();
        wizard.defineNewApplication(applicationName);
        wizard.selectFirstMethodType();
        wizard.defineMethod(methodName);
        wizard.selectJavaConnector();
        wizard.defineConnector(connectorName, "1.0.0", CONNECTOR_CLASS);
        wizard.setCompatibility("1.0.0", "4.8");
        wizard.submit();

        header.openApprovalQueue();
        Locator row = queue.findAwaitingRow(methodName, "v1");
        String applicationUrl = queue.applicationUrl(row);
        queue.startReview(row);
        queue.approve(row, buildInfo("1.0.0"));
        openPublishedVersion(application, applicationUrl, "v1").expectConnectorMidpointRanges("1.0.0 4.8 or newer");

        // 2.0.0 works only from midPoint 4.10 on, so 1.0.0 is capped at 4.9.
        openPublishedVersion(application, applicationUrl, "v1");
        editForm.openFromMethodDetail("1.0");
        editForm.changeConnectorVersion("2.0.0", "4.10", "1.0.0", "4.9");
        editForm.saveAsNewVersion();
        header.openApprovalQueue();
        row = queue.findAwaitingRow(methodName, "v2");
        queue.startReview(row);
        queue.approve(row, buildInfo("2.0.0"));
        openPublishedVersion(application, applicationUrl, "v2")
                .expectConnectorMidpointRanges("2.0.0 4.10 or newer", "1.0.0 4.8 – 4.9");

        // Filtered by a midPoint version, the methods list the connector version that works with it.
        application.open(applicationUrl);
        application.toggleMidpointFilter("4.9");
        application.expectConnectorShown(CONNECTOR_CLASS + " v1.0.0");
        application.expectConnectorNotShown(CONNECTOR_CLASS + " v2.0.0");
        application.toggleMidpointFilter("4.9");
        application.toggleMidpointFilter("4.11");
        application.expectConnectorShown(CONNECTOR_CLASS + " v2.0.0");
        application.expectConnectorNotShown(CONNECTOR_CLASS + " v1.0.0");

        // No version of the connector works with midPoint 4.2 - 4.3, so a method stating that range
        // cannot use it. Nothing is submitted.
        page.navigate("/applications");
        wizard.open();
        wizard.selectExistingApplication(applicationName);
        wizard.selectFirstMethodType();
        wizard.defineMethod(refusedMethodName);
        wizard.selectExistingConnector(connectorName);
        wizard.expectMidpointRangeRefusedForConnector("1.0.0", "4.2", "4.3");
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
