/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.List;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;

public record IncludedConnectorDto(
        String className,       // connector.fully_qualified_class_name
        String displayName,     // connector.display_name
        String version,         // connector_bundle_version.bundle_version of the connector's current version
        String description,     // connector.description
        List<ConnectorTagDto> tags // connector_connector_tag + connector_tag
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.matches("className", className, CatalogRules.CLASS_NAME, "a fully qualified class name");
        CatalogRules.connectorVersion(v, "version", version);
        v.each("tags", tags);
    }
}
