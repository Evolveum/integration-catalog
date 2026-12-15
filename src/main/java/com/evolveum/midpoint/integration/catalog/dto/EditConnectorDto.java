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
 * Payload for editing an existing connector linked to an integration method revision. The connector is
 * identified by its id in the request path.
 */
public record EditConnectorDto(
        // -- metadata ------------------------------------------------------------------------------
        String displayName,                                          // connector.display_name
        String description,                                          // connector.description
        MaintainerInputDto maintainer,                                    // connector.maintainer
        String projectHomepage,                                      // connector_bundle.project_homepage
        String supportPortal,                                        // connector_bundle.ticketing_link
        String bundleDisplayName,                                    // connector_bundle.display_name (the form's "connector bundle name")
        // -- build data ----------------------------------------------------------------------------
        String version,                                              // connector_bundle_version.bundle_version + connector.revision
        String baseVersion,                                          // the version the editor was shown, so the row it edits is named rather than guessed
        String commitTag,                                            // connector_bundle_version.commit_tag
        String pathToProject,                                        // connector_bundle_version.path_to_project
        BuildFrameworkType buildFramework,                           // connector_bundle_version.build_framework
        String className,                                            // connector_version.fully_qualified_class_name
        List<IntegrationMethodCapabilityGroupDto> connectorCapabilities, // conn_version_capability + items (replaced)
        // -- fixed after the first version ---------------------------------------------------------
        ConnectorBundle.LicenseType license,                         // connector_bundle.license
        String gitCloneUrl                                           // connector_bundle.git_clone_ulr
) implements ValidatedRequest {

    /** Version blank keeps the stored one; the form requires the rest as it does. */
    @Override
    public void validate(RequestValidation v) {
        if (v.required("displayName", displayName)) {
            v.maxLength("displayName", displayName, CatalogRules.TEXT_MAX);
        }
        if (v.required("maintainer", maintainer)) {
            v.nested("maintainer", maintainer);
        }
        v.required("license", license);
        if (v.required("gitCloneUrl", gitCloneUrl) && v.maxLength("gitCloneUrl", gitCloneUrl, CatalogRules.TEXT_MAX)) {
            v.matches("gitCloneUrl", gitCloneUrl, CatalogRules.GIT_URL, "a git link ending in .git");
        }
        if (v.required("commitTag", commitTag)) {
            v.maxLength("commitTag", commitTag, CatalogRules.TEXT_MAX);
        }
        if (!CatalogRules.isBlank(version)) {
            CatalogRules.connectorVersion(v, "version", version);
        }
        v.maxLength("baseVersion", baseVersion, CatalogRules.TEXT_MAX);
        CatalogRules.className(v, "className", className);
        CatalogRules.link(v, "projectHomepage", projectHomepage);
        CatalogRules.link(v, "supportPortal", supportPortal);
        v.maxLength("bundleDisplayName", bundleDisplayName, CatalogRules.TEXT_MAX);
        v.maxLength("pathToProject", pathToProject, CatalogRules.TEXT_MAX);
        // A missing list would clear the connector's capabilities.
        if (v.required("connectorCapabilities", connectorCapabilities)) {
            CatalogRules.connectorCapabilities(v, "connectorCapabilities", connectorCapabilities);
        }
    }
}
