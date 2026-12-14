/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

/** Version rows of the application's integration methods; the first method is expanded on load. */
public final class ApplicationDetail {

    private final Page page;
    private final Ui ui;

    public ApplicationDetail(Page page) {
        this.page = page;
        this.ui = new Ui(page);
    }

    public void open(String applicationUrl) {
        page.navigate(applicationUrl);
    }

    /** @param versionBadge the major version as the row shows it, e.g. {@code v1} for both 1.0 and 1.1 */
    public void openPublishedVersionDetails(String versionBadge) {
        Locator row = publishedVersion(versionBadge);
        // The row actions are displayed only while the row is hovered.
        row.hover();
        row.getByTestId("application-version-view-details").click();
    }

    public void expectPublishedVersion(String versionBadge) {
        assertThat(publishedVersion(versionBadge)).isVisible();
    }

    /**
     * Toggles one midPoint version in the filter, e.g. {@code 4.9}: on when it was off, off when it
     * was on. The filter dialog closes again afterwards.
     */
    public void toggleMidpointFilter(String midpointVersion) {
        ui.click("application-filter");
        ui.click("application-filter-section-versions");
        ui.element("application-filter-midpoint-version")
                .filter(new Locator.FilterOptions().setHasText(midpointVersion + " - "))
                .click();
        // The dialog closes on a click outside it.
        ui.element("application-filter-backdrop").click(new Locator.ClickOptions().setPosition(5, 5));
        ui.expectHidden("application-filter-backdrop");
    }

    /** Downloads a version's bundle when the filter leaves one midPoint version, so no picker asks. */
    public MethodDetail.DownloadedBundle downloadWithoutPicker(String versionBadge) {
        Locator row = publishedVersion(versionBadge);
        row.hover();
        Download download = page.waitForDownload(() -> row.getByTestId("application-version-download").click());
        return MethodDetail.readBundle(ui, download);
    }

    /**
     * Opens a version's download midPoint picker, checks it, and cancels it.
     *
     * @param preselected the option chosen when it opens, as shown, e.g. {@code 4.11}
     * @param options every option, as shown, newest first
     */
    public void expectDownloadMidpointOptions(String versionBadge, String preselected, String... options) {
        Locator row = publishedVersion(versionBadge);
        row.hover();
        row.getByTestId("application-version-download").click();
        assertThat(ui.element("download-midpoint-select").locator("option:checked")).hasText(preselected);
        assertThat(ui.element("download-midpoint-select").locator("option")).hasText(options);
        ui.click("download-midpoint-cancel");
        ui.expectHidden("download-midpoint-dialog");
    }

    /** Some method of the application lists the connector in exactly this form, e.g. {@code com.x.Y v1.0.0}. */
    public void expectConnectorShown(String label) {
        assertThat(connectorChip(label).first()).isVisible();
    }

    public void expectConnectorNotShown(String label) {
        assertThat(connectorChip(label)).hasCount(0);
    }

    private Locator connectorChip(String label) {
        return ui.element("application-method-connector").filter(new Locator.FilterOptions().setHasText(label));
    }

    /** For a requested application, which shows votes instead of downloads. */
    public void expectVoteCount(int votes) {
        assertThat(ui.element("application-vote-count")).hasText(votes + " vote(s)");
    }

    /** Withdraws a requested application; the page then returns to the home page. */
    public void cancelRequest() {
        ui.click("application-cancel-request");
        ui.click("cancel-request-confirm");
    }

    /** Opens the reject dialog of a version under review; the buttons show for a superuser only. */
    public void openRejectDialog(String versionBadge) {
        versionInState(versionBadge, "reviewing").getByTestId("application-version-reject").click();
    }

    public void expectRejectedVersion(String versionBadge) {
        assertThat(versionInState(versionBadge, "rejected")).isVisible();
    }

    private Locator publishedVersion(String versionBadge) {
        return versionInState(versionBadge, "published");
    }

    /** @param state the suffix of the row's status badge id, e.g. {@code published} */
    private Locator versionInState(String versionBadge, String state) {
        Locator badge = page.getByTestId("application-version-badge")
                .filter(new Locator.FilterOptions().setHasText(versionBadge));
        return ui.element("application-version-row")
                .filter(new Locator.FilterOptions().setHas(page.getByTestId("application-version-status-" + state)))
                .filter(new Locator.FilterOptions().setHas(badge));
    }
}
