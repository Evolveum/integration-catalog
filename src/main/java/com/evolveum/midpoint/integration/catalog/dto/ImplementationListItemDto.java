/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.List;
import java.util.UUID;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;

/**
 * DTO for listing integration methods in the upload form.
 * Contains data from: integration_method, connector, connector_bundle, connector_bundle_version.
 */
public record ImplementationListItemDto(
        UUID id,                           // integration_method.id
        Integer connectorId,               // connector.id (identifies the linked connector for editing)
        String name,                       // integration_method.display_name
        String description,                // integration_method.description
        String publishedDate,              // connector_bundle_version.released_date (null — no direct field yet)
        String version,                    // connector_bundle_version.revision
        String displayName,                // integration_method.display_name
        MaintainerDto maintainer,          // connector.maintainer
        String maintainerLabel,            // connector.maintainer as label
        String licenseType,                // connector_bundle.license
        String implementationDescription,  // connector.description
        String projectHomepage,            // connector_bundle.project_homepage
        String branchUrl,                  // connector_bundle_version.browse_link
        String ticketingLink,              // connector_bundle.ticketing_link
        String buildFramework,             // connector_bundle_version.build_framework
        String gitCloneUrl,                // connector_bundle.git_clone_ulr
        String pathToProjectDirectory,     // connector_bundle_version.path_to_project
        String className,                  // connector.fully_qualified_class_name
        String connectorDisplayName,       // connector.display_name
        String bundleDisplayName,          // connector_bundle.display_name (shown as "connector bundle name")
        String bundleName,                 // connector_bundle.bundle_name (technical identity, not shown)
        String bundleFramework,            // connector_bundle.framework
        String commitTag,                  // connector_bundle_version.commit_tag
        List<ObjectClassCapabilityDto> objectClassCapabilities, // conn_version_capability + items
        String connectorMinVersion,        // integration_method_connector.connector_minversion
        String connectorMaxVersion,        // integration_method_connector.connector_maxversion
        // Whether the bundle is still on its first version, i.e. whether the edit form may still offer
        // the fields that are fixed once a version has been published (license, git clone URL).
        boolean initialVersion,
        List<ConnectorTagDto> connectorTags, // connector_connector_tag + connector_tag
        String artifactUrl                   // connector_bundle_version.artifact_url
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("id", id);
        CatalogRules.connectorVersion(v, "version", version);
        v.nested("maintainer", maintainer);
        v.matches("className", className, CatalogRules.CLASS_NAME, "a fully qualified class name");
        v.each("objectClassCapabilities", objectClassCapabilities);
        CatalogRules.connectorVersion(v, "connectorMinVersion", connectorMinVersion);
        CatalogRules.connectorVersion(v, "connectorMaxVersion", connectorMaxVersion);
        v.each("connectorTags", connectorTags);
    }
}
