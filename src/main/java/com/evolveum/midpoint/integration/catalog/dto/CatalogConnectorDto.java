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
import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;

public record CatalogConnectorDto(
        Integer id,               // connector_bundle.id  (identifies the bundle in the catalog list only)
        Integer connectorId,      // connector.id  (sent as existingConnectorId, to link this very connector)
        String displayName,       // connector.display_name
        String description,       // connector.description
        String version,           // latest published connector_bundle_version.bundle_version
        String bundleDisplayName, // connector_bundle.display_name
        MaintainerDto maintainer, // connector.maintainer
        String maintainerLabel,   // connector.maintainer as label
        String licenseType,       // connector_bundle.license
        String buildFramework,    // latest connector_bundle_version.build_framework
        String bundleFramework,   // connector_bundle.framework
        String projectHomepage,   // connector_bundle.project_homepage
        String branchUrl,         // latest connector_bundle_version.browse_link
        String gitCloneUrl,       // connector_bundle.git_clone_ulr
        String ticketingLink,     // connector_bundle.ticketing_link
        String commitTag,         // latest connector_bundle_version.commit_tag
        String pathToProject,     // latest connector_bundle_version.path_to_project
        String className,         // connector.fully_qualified_class_name
        List<ObjectClassCapabilityDto> objectClassCapabilities, // conn_version_capability + items
        List<ConnectorTagDto> tags // connector_connector_tag + connector_tag
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("id", id);
        v.required("connectorId", connectorId);
        CatalogRules.connectorVersion(v, "version", version);
        v.nested("maintainer", maintainer);
        v.oneOf("licenseType", licenseType, ConnectorBundle.LicenseType.class);
        v.oneOf("buildFramework", buildFramework, BuildFrameworkType.class);
        v.oneOf("bundleFramework", bundleFramework, ConnectorBundle.FrameworkType.class);
        v.matches("className", className, CatalogRules.CLASS_NAME, "a fully qualified class name");
        v.each("objectClassCapabilities", objectClassCapabilities);
        v.each("tags", tags);
    }
}
