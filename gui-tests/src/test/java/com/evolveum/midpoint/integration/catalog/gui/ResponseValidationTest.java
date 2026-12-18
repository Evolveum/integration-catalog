/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import com.evolveum.midpoint.integration.catalog.gui.framework.AbstractGuiTest;
import com.evolveum.midpoint.integration.catalog.gui.pages.Header;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.APIResponse;
import org.junit.jupiter.api.Test;

/**
 * The backend refuses to send a response that breaks its own rules (a 500 instead). These read the
 * catalog's listings against the real data, so a rule that the stored data does not meet shows up
 * here as a failing endpoint rather than as a broken page. Read-only: no test data is created.
 */
class ResponseValidationTest extends AbstractGuiTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void publicListingsAreSent() throws Exception {
        List<String> failures = new ArrayList<>();
        for (String path : List.of(
                "/api/environment",
                "/api/links",
                "/api/footer",
                "/api/integration-method-types",
                "/api/midpoint-versions",
                "/api/countries-of-origin",
                "/api/application-tags",
                "/api/categories/counts",
                "/api/capabilities",
                "/api/license-types",
                "/api/connectors/catalog",
                "/api/integration-methods/tiers")) {
            read(path, failures);
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** Every application detail, with its methods, as the detail page loads them. */
    @Test
    void everyApplicationIsSent() throws Exception {
        List<String> failures = new ArrayList<>();
        JsonNode applications = read("/api/applications", failures);
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertFalse(applications.isEmpty(), "The catalog lists no application to check");

        for (JsonNode application : applications) {
            String id = application.path("id").asText();
            read("/api/applications/" + id, failures);
            read("/api/applications/" + id + "/implementations", failures);
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** A request keeps its votes but no longer carries the whole application row. */
    @Test
    void requestIsSentWithoutTheApplicationRow() throws Exception {
        List<String> failures = new ArrayList<>();
        JsonNode requested = null;
        for (JsonNode application : read("/api/applications", failures)) {
            if (application.path("lifecycleState").asText().equals("REQUESTED")) {
                requested = application;
                break;
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        if (requested == null) {
            return; // no request in this catalog to check
        }

        JsonNode request = read("/api/applications/" + requested.path("id").asText() + "/request", failures);
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertTrue(request.path("application").isMissingNode(), request.toString());
        assertEquals(requested.path("id").asText(), request.path("applicationId").asText());
        assertTrue(request.path("votes").isArray(), request.toString());
    }

    @Test
    void contributorListingsAreSent() throws Exception {
        new Header(page).signIn(CONTRIBUTOR);

        List<String> failures = new ArrayList<>();
        for (String path : List.of(
                "/api/auth/me",
                "/api/auth/me/integration-methods",
                "/api/auth/me/connectors",
                "/api/recently-used")) {
            read(path, failures);
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void superuserListingsAreSent() throws Exception {
        new Header(page).signIn(SUPERUSER);

        List<String> failures = new ArrayList<>();
        for (String path : List.of(
                "/api/auth/me",
                "/api/auth/all-maintainers",
                "/api/review-queue",
                "/api/all-connectors",
                "/api/all-integration-methods")) {
            read(path, failures);
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** Collects a non-200 instead of failing at once, so one run names every broken endpoint. */
    private JsonNode read(String path, List<String> failures) throws Exception {
        APIResponse response = page.request().get(path);
        if (response.status() != 200) {
            failures.add("GET " + path + " -> " + response.status() + " " + response.text());
            return JSON.createArrayNode();
        }
        return JSON.readTree(response.text());
    }
}
