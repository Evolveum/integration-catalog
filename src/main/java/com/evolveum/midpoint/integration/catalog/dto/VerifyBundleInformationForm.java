/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class VerifyBundleInformationForm implements ValidatedRequest {
    private String version;                     // connector_bundle_version.bundle_version
    private String className;                   // connector.fully_qualified_class_name
    private String bundleName;                  // connector_bundle.bundle_name
    private String integrationMethodRevision;   // integration_method.revision
    private String connectorBundleVersionId;
    private String connectorBundleVersionRevision;
    private String connectorVersionId;
    private String connectorVersionRevision;

    @Override
    public void validate(RequestValidation v) {
        if (v.required("bundleName", bundleName)) {
            v.maxLength("bundleName", bundleName, CatalogRules.TEXT_MAX);
        }
        if (v.required("version", version)) {
            CatalogRules.connectorVersion(v, "version", version);
        }
        if (v.required("className", className)) {
            CatalogRules.className(v, "className", className);
        }
        CatalogRules.revision(v, "integrationMethodRevision", integrationMethodRevision);
        CatalogRules.buildIdentity(v, connectorBundleVersionId, connectorBundleVersionRevision,
                connectorVersionId, connectorVersionRevision);
    }
}
