/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */
package com.evolveum.midpoint.integration.catalog.util;

import com.evolveum.midpoint.integration.catalog.object.Connector;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundleVersion;
import com.evolveum.midpoint.integration.catalog.object.ConnectorVersion;
import com.evolveum.midpoint.integration.catalog.object.IntegrationMethodConnector;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectorVersionsTest {

    @Test
    void usesNewestVersionWithoutMax() {
        assertThat(usedVersion(null, "1.0.0", "1.10.0", "1.9.0")).isEqualTo("1.10.0");
    }

    @Test
    void neverGoesAboveMax() {
        assertThat(usedVersion("1.9.5", "1.0.0", "1.10.0", "1.9.0")).isEqualTo("1.9.0");
        assertThat(usedVersion("1.9", "1.9.0", "2.0.0")).isEqualTo("1.9.0");
    }

    @Test
    void nothingWhenEveryVersionIsAboveMax() {
        assertThat(usedVersion("0.9", "1.0.0", "2.0.0")).isNull();
    }

    @Test
    void picksNewestVersionThatWorksWithTheMidpointVersion() {
        // 1.0.0 runs on midPoint ids 3-7, 2.0.0 only from 8 on.
        IntegrationMethodConnector link = link(null, version("1.0.0", 1, 3, 7), version("2.0.0", 2, 8, null));
        assertThat(versionOn(link, null)).isEqualTo("2.0.0");
        assertThat(versionOn(link, 9)).isEqualTo("2.0.0");
        assertThat(versionOn(link, 5)).isEqualTo("1.0.0");
        assertThat(versionOn(link, 2)).isNull();
    }

    @Test
    void versionWithoutRangeWorksWithEveryMidpoint() {
        assertThat(versionOn(link(null, version("1.0.0", 1, null, null)), 1)).isEqualTo("1.0.0");
    }

    @Test
    void midpointChoiceStillRespectsTheLinksMax() {
        IntegrationMethodConnector link = link("1.5", version("1.0.0", 1, 3, null), version("2.0.0", 2, 3, null));
        assertThat(versionOn(link, 5)).isEqualTo("1.0.0");
    }

    @Test
    void rangesOverlapOnlyWhenTheyShareAVersion() {
        assertThat(MidpointRanges.overlap(3, 5, 5, null)).isTrue();
        assertThat(MidpointRanges.overlap(3, 5, 6, 8)).isFalse();
        assertThat(MidpointRanges.overlap(null, null, 6, 8)).isTrue();
        assertThat(MidpointRanges.overlap(7, null, null, 6)).isFalse();
    }

    @Test
    void comparesPartsNumerically() {
        assertThat(ConnectorVersions.compare("1.10", "1.9")).isPositive();
        assertThat(ConnectorVersions.compare("1.0", "1.0.0")).isZero();
        assertThat(ConnectorVersions.compare("1.5.0.333", "1.5.0")).isPositive();
    }

    private static String usedVersion(String max, String... versions) {
        Connector connector = new Connector();
        List<ConnectorVersion> rows = new ArrayList<>();
        int id = 1;
        for (String version : versions) {
            ConnectorBundleVersion cbv = new ConnectorBundleVersion();
            cbv.setBundleVersion(version);
            ConnectorVersion cv = new ConnectorVersion();
            cv.setId(id++);
            cv.setRevision(version);
            cv.setConnectorBundleVersion(cbv);
            rows.add(cv);
        }
        connector.setConnectorVersions(rows);
        IntegrationMethodConnector link = new IntegrationMethodConnector();
        link.setConnector(connector);
        link.setConnectorMaxVersion(max);
        return ConnectorVersions.used(link).map(ConnectorVersions::versionOf).orElse(null);
    }

    private static ConnectorVersion version(String version, int id, Integer midpointMin, Integer midpointMax) {
        ConnectorBundleVersion cbv = new ConnectorBundleVersion();
        cbv.setBundleVersion(version);
        ConnectorVersion cv = new ConnectorVersion();
        cv.setId(id);
        cv.setRevision(version);
        cv.setConnectorBundleVersion(cbv);
        cv.setMidpointMinVersionId(midpointMin);
        cv.setMidpointMaxVersionId(midpointMax);
        return cv;
    }

    private static IntegrationMethodConnector link(String max, ConnectorVersion... versions) {
        Connector connector = new Connector();
        connector.setConnectorVersions(new ArrayList<>(List.of(versions)));
        IntegrationMethodConnector link = new IntegrationMethodConnector();
        link.setConnector(connector);
        link.setConnectorMaxVersion(max);
        return link;
    }

    private static String versionOn(IntegrationMethodConnector link, Integer midpointVersionId) {
        return ConnectorVersions.used(link, midpointVersionId).map(ConnectorVersions::versionOf).orElse(null);
    }
}
