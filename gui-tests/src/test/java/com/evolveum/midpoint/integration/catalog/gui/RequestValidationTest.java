/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.gui.framework.AbstractGuiTest;
import com.evolveum.midpoint.integration.catalog.gui.pages.Header;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;
import org.junit.jupiter.api.Test;

/**
 * Invalid requests are refused with a 400 that names every rejected field, before anything is
 * stored. Checks responses, not the UI; the requests are all refused, so no test data is created.
 */
class RequestValidationTest extends AbstractGuiTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void malformedRevisionInThePathIsRefused() throws Exception {
        APIResponse response = page.request().get("/api/integration-method/" + UUID.randomUUID() + "/latest/tutorial");

        assertEquals(400, response.status(), response.text());
        assertEquals(List.of("revision"), rejectedFields(response));
    }

    @Test
    void requestWithoutTheStarredFieldsIsRefused() throws Exception {
        new Header(page).signIn(CONTRIBUTOR);

        APIResponse response = postRequest("{}");

        assertEquals(400, response.status(), response.text());
        assertEquals(List.of("integrationApplicationName", "description", "integrationNeed",
                "integrationMethodTypeId", "openToCollaborate"), rejectedFields(response));
    }

    /** The requester comes from the session; a client that still sends one is told so. */
    @Test
    void unknownFieldIsRefusedNotIgnored() throws Exception {
        new Header(page).signIn(CONTRIBUTOR);

        APIResponse response = postRequest("{\"integrationApplicationName\": \"x\", \"requester\": \"someone@example.com\"}");

        assertEquals(400, response.status(), response.text());
        assertEquals(List.of("requester"), rejectedFields(response));
    }

    /** As the SPA sends it: the session cookie, plus the CSRF token copied from its cookie. */
    private APIResponse postRequest(String body) {
        String csrfToken = page.context().cookies().stream()
                .filter(cookie -> cookie.name.equals("IC-XSRF-TOKEN"))
                .map(cookie -> cookie.value)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No IC-XSRF-TOKEN cookie after signing in"));
        return page.request().post("/api/requests", RequestOptions.create()
                .setHeader("Content-Type", "application/json")
                .setHeader("X-IC-XSRF-TOKEN", csrfToken)
                .setData(body));
    }

    private static List<String> rejectedFields(APIResponse response) throws Exception {
        List<String> fields = new ArrayList<>();
        for (JsonNode error : JSON.readTree(response.text()).path("errors")) {
            fields.add(error.path("field").asText());
        }
        return fields;
    }
}
