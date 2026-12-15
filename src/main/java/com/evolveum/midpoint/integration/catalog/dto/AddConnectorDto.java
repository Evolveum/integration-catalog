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

import java.util.List;

/**
 * Payload for adding a connector to an existing integration method revision.
 * When {@code existingConnectorId} is set, that catalog connector is linked directly;
 * otherwise a new connector (with its bundle and version) is created.
 */
public record AddConnectorDto(
        Integer existingConnectorId,                                 // connector.id (when linking an existing connector)
        String displayName,                                          // connector.display_name
        String description,                                          // connector.description
        MaintainerInputDto maintainer,                                    // connector.maintainer
        ConnectorBundle.FrameworkType framework,                     // connector_bundle.framework
        ConnectorBundle.LicenseType license,                         // connector_bundle.license
        String projectHomepage,                                      // connector_bundle.project_homepage
        String gitCloneUrl,                                          // connector_bundle.git_clone_ulr
        BuildFrameworkType buildFramework,                           // connector_bundle.build_framework
        String pathToProject,                                        // connector_bundle_version.path_to_project
        String className,                                            // connector.fully_qualified_class_name
        String bundleDisplayName,                                    // connector_bundle.display_name (the form's "connector bundle name")
        String version,                                              // connector_bundle_version.bundle_version
        String commitTag,                                            // connector_bundle_version.commit_tag
        Integer midpointMinVersion,                                  // integration_method.midpoint_minversion
        Integer midpointMaxVersion,                                  // integration_method.midpoint_maxversion
        String connectorVersionFrom,                                 // integration_method_connector.connector_minversion
        String connectorVersionTo,                                   // integration_method_connector.connector_maxversion
        List<IntegrationMethodCapabilityGroupDto> connectorCapabilities // conn_version_capability + items
) implements ValidatedRequest {

    /** A linked connector keeps its own data: only the link (versions, midPoint range) is read then. */
    @Override
    public void validate(RequestValidation v) {
        CatalogRules.midpointRange(v, "midpointMinVersion", midpointMinVersion,
                "midpointMaxVersion", midpointMaxVersion, false);
        CatalogRules.connectorVersionRange(v, "connectorVersionFrom", connectorVersionFrom,
                "connectorVersionTo", connectorVersionTo, false);
        if (existingConnectorId != null) {
            return;
        }
        CatalogRules.newConnector(v, new CatalogRules.NewConnector(displayName, version, license, framework,
                buildFramework, maintainer, gitCloneUrl, commitTag, className, projectHomepage, pathToProject,
                bundleDisplayName));
        CatalogRules.connectorCapabilities(v, "connectorCapabilities", connectorCapabilities);
    }
}
