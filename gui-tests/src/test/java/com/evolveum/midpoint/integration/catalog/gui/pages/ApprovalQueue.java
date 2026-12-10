/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.OptionalInt;

import com.evolveum.midpoint.integration.catalog.gui.framework.SupportPortal;
import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;
import com.microsoft.playwright.Locator;

/** Works with the support portal on or off; see {@link SupportPortal}. */
public final class ApprovalQueue {

    private final Ui ui;
    private final SupportPortal portal;

    public ApprovalQueue(Ui ui, SupportPortal portal) {
        this.ui = ui;
        this.portal = portal;
    }

    /** @param versionBadge the major version as the row shows it, e.g. {@code v1} for both 1.0 and 1.1 */
    public Locator findAwaitingRow(String methodName, String versionBadge) {
        ui.fill("approval-queue-search", methodName);
        Locator row = ui.element("approval-queue-row").filter(new Locator.FilterOptions().setHasText(methodName));
        assertThat(row.getByTestId("approval-queue-status-awaiting")).isVisible();
        assertThat(row.getByTestId("approval-queue-version")).hasText(versionBadge);
        return row;
    }

    public String applicationUrl(Locator row) {
        return row.getByTestId("approval-queue-application-link").getAttribute("href");
    }

    public void startReview(Locator row) {
        row.getByTestId("approval-queue-start-review").click();
        ui.click("start-review-confirm");
        assertThat(row.getByTestId("approval-queue-status-reviewing")).isVisible();
    }

    /** For a version with a connector that has no build data yet: fills it by hand, so no Jenkins build is needed. */
    public void approve(Locator row, ManualBuildInfo build) {
        openApproveDialog(row);
        new ApprovalDialog(ui).fillBuildInfo(build);
        confirmApproval();
    }

    /** For a version whose connectors all have build data already. */
    public void approve(Locator row) {
        openApproveDialog(row);
        confirmApproval();
    }

    /**
     * Opens the approve dialog of a version under review, fills its build data and stops at the
     * ticket step, so the caller can check what the ticket allows.
     */
    public ApprovalDialog openTicketStep(Locator row, ManualBuildInfo build) {
        openApproveDialog(row);
        ApprovalDialog dialog = new ApprovalDialog(ui);
        dialog.fillBuildInfo(build);
        dialog.continueToTicket();
        return dialog;
    }

    private void openApproveDialog(Locator row) {
        row.getByTestId("approval-queue-actions").click();
        row.getByTestId("approval-queue-approve").click();
    }

    /**
     * The ticket step ends in one of three ways: no ticket (portal off, or not opened yet), a ticket
     * already closed, or an open ticket, which is closed in the portal and then rechecked.
     */
    private void confirmApproval() {
        ApprovalDialog dialog = new ApprovalDialog(ui);
        dialog.continueToTicket();
        OptionalInt openTicket = dialog.blockingTicketId();
        if (openTicket.isPresent()) {
            portal.closeTicket(openTicket.getAsInt());
            dialog.refreshAndExpectReady();
        }
        dialog.confirm();
    }

    /** @param downloadLink {@code null} for a connector without an artifact URL */
    public record ManualBuildInfo(String bundleName, String version, String className, String downloadLink) {
    }
}
