/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.UUID;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;

/**
 * DTO representing a connector linked to an integration method that lacks download info
 * (no artifactUrl/browseLink set, meaning no build was triggered via Jenkins).
 */
public record ConnectorWithoutDownloadDto(
        Integer connectorId,
        String connectorName,
        String className,
        String bundleName,
        String version,
        String connectorVersionId,
        String connectorVersionRevision,
        UUID integrationMethodId,
        String integrationMethodRevision,
        boolean newConnector  // never published: only such a connector may be marked as without an artifact URL
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("connectorId", connectorId);
        v.matches("className", className, CatalogRules.CLASS_NAME, "a fully qualified class name");
        CatalogRules.connectorVersion(v, "version", version);
        v.required("integrationMethodId", integrationMethodId);
        CatalogRules.revision(v, "integrationMethodRevision", integrationMethodRevision);
    }
}