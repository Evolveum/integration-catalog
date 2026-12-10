/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui;

import java.util.OptionalInt;

import com.evolveum.midpoint.integration.catalog.gui.framework.AbstractGuiTest;
import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;
import com.evolveum.midpoint.integration.catalog.gui.pages.ApplicationDetail;
import com.evolveum.midpoint.integration.catalog.gui.pages.ApprovalDialog;
import com.evolveum.midpoint.integration.catalog.gui.pages.ApprovalQueue;
import com.evolveum.midpoint.integration.catalog.gui.pages.Header;
import com.evolveum.midpoint.integration.catalog.gui.pages.PublishWizard;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * The review ticket's status decides which of approve and reject the dialog allows: "Closed" only
 * approval, "Rejected" only rejection (task 12675: OpenProject counts both as closed, so a rejected
 * ticket used to unlock the approval). Needs the support portal on, and is skipped without it.
 */
class TicketStatusGateTest extends AbstractGuiTest {

    private static final String CONNECTOR_VERSION = "1.0.0";
    private static final String CONNECTOR_CLASS = "com.evolveum.e2e.E2eConnector";

    private final long runId = System.currentTimeMillis();
    private final String methodName = "e2e_" + runId + "_ticket_gate_method";

    @Test
    void aRejectedTicketBlocksApprovalAndAClosedOneBlocksRejection() {
        Header header = new Header(page);
        header.signIn(CONTRIBUTOR);
        new PublishWizard(ui).publishNewMethod("e2e_" + runId + "_ticket_gate_app", methodName,
                "e2e_" + runId + "_ticket_gate_connector", CONNECTOR_VERSION, CONNECTOR_CLASS);

        try (BrowserContext superuserContext = newContext()) {
            Page superuserPage = superuserContext.newPage();
            Header superuserHeader = new Header(superuserPage);
            ApprovalQueue queue = new ApprovalQueue(new Ui(superuserPage), SUPPORT_PORTAL);
            superuserHeader.signIn(SUPERUSER);

            superuserHeader.openApprovalQueue();
            Locator row = queue.findAwaitingRow(methodName, "v1");
            String applicationUrl = queue.applicationUrl(row);
            queue.startReview(row);

            // A new ticket blocks the approval, and rejecting it in the portal must not unlock it.
            ApprovalDialog approval = queue.openTicketStep(row, new ApprovalQueue.ManualBuildInfo(
                    "e2e-" + runId + "-ticket-gate-bundle", CONNECTOR_VERSION, CONNECTOR_CLASS, null));
            OptionalInt ticket = approval.blockingTicketId();
            Assumptions.assumeTrue(ticket.isPresent(),
                    "needs the support portal: without a ticket there is no status to gate on");
            int ticketId = ticket.getAsInt();
            SUPPORT_PORTAL.rejectTicket(ticketId);
            approval.refreshAndExpectBlocked("Rejected");
            approval.cancel();

            // The reverse: a closed ticket blocks the rejection until the ticket is rejected.
            SUPPORT_PORTAL.closeTicket(ticketId);
            ApplicationDetail application = new ApplicationDetail(superuserPage);
            application.open(applicationUrl);
            application.openRejectDialog("v1");
            ApprovalDialog rejection = new ApprovalDialog(new Ui(superuserPage));
            rejection.blockingTicketId();
            rejection.expectBlocked("Closed");

            SUPPORT_PORTAL.rejectTicket(ticketId);
            rejection.refreshAndExpectReady();
            rejection.confirm();
            application.expectRejectedVersion("v1");
        }
    }
}
