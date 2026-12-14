/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.evolveum.midpoint.integration.catalog.gui.framework.Ui;
import com.microsoft.playwright.Download;

/** The detail page of one integration method version; the tests' methods have one connector. */
public final class MethodDetail {

    private final Ui ui;

    public MethodDetail(Ui ui) {
        this.ui = ui;
    }

    public void expectConnectorVersion(String version) {
        assertThat(ui.element("method-detail-connector-version")).hasText(version);
    }

    /** @param range the midPoint range of the connector version the method uses, as shown, e.g. {@code 4.8 – 4.9} */
    public void expectConnectorMidpointRange(String range) {
        assertThat(ui.element("method-detail-connector-midpoint-range")).hasText(range);
    }

    public void expectConnectorDescription(String description) {
        assertThat(ui.element("method-detail-connector-description")).containsText(description);
    }

    /** Downloads the method's ZIP bundle for the midPoint version the picker preselects. */
    public DownloadedBundle download() {
        return download(null);
    }

    /**
     * Downloads the method's ZIP bundle: the tutorial, its files and the connector build files.
     *
     * @param midpointVersion as the picker lists it, e.g. {@code 4.8}; null keeps the preselected one
     */
    public DownloadedBundle download(String midpointVersion) {
        ui.click("method-detail-download");
        if (midpointVersion != null) {
            ui.selectByLabel("download-midpoint-select", midpointVersion);
        }
        return readBundle(ui, ui.download("download-midpoint-confirm"));
    }

    /** Reads a downloaded bundle, after dismissing the setup steps shown on any download page. */
    static DownloadedBundle readBundle(Ui ui, Download download) {
        // The setup steps shown after a download cover the page until they are dismissed.
        ui.click("download-info-understood");
        ui.expectHidden("download-info-understood");
        List<String> entries = new ArrayList<>();
        String connectorsMetadata = "";
        try (ZipFile zip = new ZipFile(download.path().toFile())) {
            zip.stream().map(ZipEntry::getName).forEach(entries::add);
            ZipEntry metadata = zip.getEntry("metadata/connectors.json");
            if (metadata != null) {
                connectorsMetadata = new String(zip.getInputStream(metadata).readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The downloaded bundle is not a readable ZIP", e);
        }
        return new DownloadedBundle(download.suggestedFilename(), entries, connectorsMetadata);
    }

    /**
     * Opens the download's midPoint version picker, checks it, and cancels it.
     *
     * @param preselected the option chosen when it opens, as shown, e.g. {@code 4.10 (current)}
     * @param options every option, as shown, newest first
     */
    public void expectDownloadMidpointOptions(String preselected, String... options) {
        ui.click("method-detail-download");
        assertThat(ui.element("download-midpoint-select").locator("option:checked")).hasText(preselected);
        assertThat(ui.element("download-midpoint-select").locator("option")).hasText(options);
        ui.click("download-midpoint-cancel");
        ui.expectHidden("download-midpoint-dialog");
    }

    /**
     * @param entries the paths inside the ZIP, e.g. {@code connectors/x.jar} or {@code ERROR.txt}
     * @param connectorsMetadata metadata/connectors.json as it is in the ZIP, empty when missing
     */
    public record DownloadedBundle(String fileName, List<String> entries, String connectorsMetadata) {

        private static final Pattern REVISION = Pattern.compile("\"revision\"\\s*:\\s*\"([^\"]*)\"");

        public boolean hasConnectorJar() {
            return entries.stream().anyMatch(entry -> entry.startsWith("connectors/") && entry.endsWith(".jar"));
        }

        /** The version of each connector the bundle was built with, as metadata/connectors.json states it. */
        public List<String> connectorVersions() {
            List<String> versions = new ArrayList<>();
            Matcher matcher = REVISION.matcher(connectorsMetadata);
            while (matcher.find()) {
                versions.add(matcher.group(1));
            }
            return versions;
        }
    }
}
