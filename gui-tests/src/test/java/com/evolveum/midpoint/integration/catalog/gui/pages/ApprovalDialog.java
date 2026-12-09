/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;
import com.microsoft.playwright.Locator;

/** The approve/reject dialog's support-ticket step, which waits for the ticket's status in the portal. */
public final class ApprovalDialog {

    private static final Pattern TICKET_ID = Pattern.compile("#(\\d+)");

    private final Ui ui;

    public ApprovalDialog(Ui ui) {
        this.ui = ui;
    }

    /** For a connector with no build data yet: fills it by hand, so no Jenkins build is needed. */
    public void fillBuildInfo(ApprovalQueue.ManualBuildInfo build) {
        ui.click("approval-manual-fill");
        ui.fill("manual-fill-bundle-name", build.bundleName());
        ui.fill("manual-fill-version", build.version());
        ui.fill("manual-fill-class-name", build.className());
        if (build.downloadLink() == null) {
            // Offered only for a connector's first version; its later versions inherit the choice.
            ui.check("manual-fill-artifact-urlless");
        } else {
            ui.fill("manual-fill-download-link", build.downloadLink());
        }
        ui.click("manual-fill-submit");
    }

    /** For an approval: past the build data step, which needs every connector to have build data. */
    public void continueToTicket() {
        ui.expectVisible("approval-build-info-complete");
        ui.click("approval-continue");
    }

    /**
     * Waits for the ticket step to settle. Empty when there is no ticket (portal off, or not opened
     * yet) or when the ticket already allows the action; otherwise the id of the ticket that blocks it.
     */
    public OptionalInt blockingTicketId() {
        // The id reads just "#" while the ticket is loading, so only a number means it was read.
        Locator openTicket = openTicket();
        ui.element("approval-no-ticket").or(ui.element("approval-ticket-ready")).or(openTicket).first().waitFor();
        if (!openTicket.isVisible()) {
            return OptionalInt.empty();
        }
        Matcher id = TICKET_ID.matcher(openTicket.textContent());
        id.find();
        return OptionalInt.of(Integer.parseInt(id.group(1)));
    }

    /** Reads the ticket again and expects it to still block the action, now in {@code status}. */
    public void refreshAndExpectBlocked(String status) {
        ui.click("approval-refresh");
        expectBlocked(status);
    }

    public void expectBlocked(String status) {
        assertThat(ui.element("approval-dialog")).containsText("is " + status + ".");
        assertThat(openTicket()).isVisible();
        assertThat(ui.element("approval-confirm")).isDisabled();
    }

    public void refreshAndExpectReady() {
        ui.click("approval-refresh");
        ui.expectVisible("approval-ticket-ready");
        assertThat(ui.element("approval-confirm")).isEnabled();
    }

    public void confirm() {
        ui.click("approval-confirm");
        ui.expectHidden("approval-dialog");
    }

    public void cancel() {
        ui.click("approval-cancel");
        ui.expectHidden("approval-dialog");
    }

    private Locator openTicket() {
        return ui.element("approval-ticket-id").filter(new Locator.FilterOptions().setHasText(TICKET_ID));
    }
}
