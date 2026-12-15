/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

import java.util.List;

/**
 * Created by Dominik.
 */
public record UploadIntegrationDto(
        PublishApplicationDto application,                                        // application table
        UploadIntegrationMethodDto integrationMethod,                             // integration_method table
        UploadConnectorDto connector,                                             // connector + connector_bundle tables
        List<IntegrationMethodObjectCapabilitiesDto> integrationMethodCapabilities, // integration_method_capability / integration_method_capability_item
        List<IntegrationMethodCapabilityGroupDto> connectorCapabilities           // conn_version_capability / conn_version_capability_item
) implements ValidatedRequest {

    public UploadIntegrationDto withApplication(PublishApplicationDto application) {
        return new UploadIntegrationDto(application, integrationMethod, connector,
                integrationMethodCapabilities, connectorCapabilities);
    }

    @Override
    public void validate(RequestValidation v) {
        if (v.required("application", application)) {
            v.nested("application", application);
        }
        if (v.required("integrationMethod", integrationMethod)) {
            v.nested("integrationMethod", integrationMethod);
        }
        if (v.required("connector", connector)) {
            v.nested("connector", connector);
        }
        if (integrationMethod != null && integrationMethod.maintainer() == null
                && connector != null && connector.maintainer() == null) {
            v.reject("integrationMethod.maintainer", "Required (or a connector maintainer to fall back on).");
        }
        CatalogRules.methodCapabilities(v, "integrationMethodCapabilities", integrationMethodCapabilities,
                CatalogRules.TEXT_MAX);
        // Read for a new connector only; a linked connector keeps its own.
        if (connector != null && connector.existingConnectorId() == null) {
            CatalogRules.connectorCapabilities(v, "connectorCapabilities", connectorCapabilities);
        }
    }
}
