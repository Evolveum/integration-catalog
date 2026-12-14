/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.evolveum.midpoint.integration.catalog.gui.framework.AbstractGuiTest;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;

/**
 * The footer's "Report error" opens the report page: the error page's report part without an
 * error, carrying the page the user came from. Needs catalog.links.report-issue-url set; no test
 * data is created.
 */
class ReportErrorTest extends AbstractGuiTest {

    @Test
    void footerLinkOpensReportWithThePreviousPage() {
        page.navigate("/support-tiers");
        page.locator("footer").getByRole(AriaRole.LINK, new Locator.GetByRoleOptions()
                .setName("Report error")).click();

        assertThat(page).hasURL(Pattern.compile("/report-error$"));
        assertThat(ui.element("report-issue-text")).containsText("Address: /support-tiers");
        ui.expectVisible("report-copy-issue-text");
        assertThat(ui.element("report-issue-link")).hasAttribute("href",
                Pattern.compile("^https?://"));
    }

    @Test
    void errorPageStillHidesTheReportUntilAsked() {
        page.navigate("/no-such-page");

        ui.expectHidden("report-issue-text");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Report this problem")).click();
        assertThat(ui.element("report-issue-text")).containsText("Error 404: Page not found");
    }
}
