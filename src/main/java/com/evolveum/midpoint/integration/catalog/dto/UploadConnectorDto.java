/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/** The connector half of a publish request. */
public record UploadConnectorDto(
        String displayName,                      // connector.display_name
        ConnectorBundle.FrameworkType framework, // connector_bundle.framework
        String version,                          // connector_bundle_version.bundle_version
        ConnectorBundle.LicenseType license,     // connector_bundle.license
        BuildFrameworkType buildFramework,       // connector_bundle.build_framework
        String description,                      // connector.description
        MaintainerInputDto maintainer,           // connector.maintainer
        String projectHomepage,                  // connector_bundle.project_homepage
        String ticketingSystemLink,              // connector_bundle.ticketing_link
        String gitCloneUrl,                      // connector_bundle.git_clone_ulr
        String className,                        // connector.fully_qualified_class_name
        String pathToProject,                    // connector_bundle_version.path_to_project
        String commitTag,                        // connector_bundle_version.commit_tag
        String bundleDisplayName,                // connector_bundle.display_name (the form's "bundle name")
        Integer existingConnectorId,             // connector.id (when linking a connector already published)
        String connectorMinVersion,              // integration_method_connector.connector_min_version
        String connectorMaxVersion               // integration_method_connector.connector_max_version
) implements ValidatedRequest {

    /**
     * A connector already in the catalog is linked as it is: only the link's version range (and
     * the maintainer, the method's fallback) is read, so only that is checked.
     */
    @Override
    public void validate(RequestValidation v) {
        CatalogRules.connectorVersionRange(v, "connectorMinVersion", connectorMinVersion,
                "connectorMaxVersion", connectorMaxVersion, true);
        if (existingConnectorId != null) {
            v.nested("maintainer", maintainer);
            return;
        }
        CatalogRules.newConnector(v, new CatalogRules.NewConnector(displayName, version, license, framework,
                buildFramework, maintainer, gitCloneUrl, commitTag, className, projectHomepage, pathToProject,
                bundleDisplayName));
        CatalogRules.link(v, "ticketingSystemLink", ticketingSystemLink);
    }
}
