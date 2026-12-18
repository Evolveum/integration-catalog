/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.form;

import com.evolveum.midpoint.integration.catalog.object.CapabilityType;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Setter
@Getter
public class ContinueForm implements ValidatedRequest {
    private String connectorBundle;
    private String connectorVersion;
    private String integrationMethodRevision;
    /** Sent by the build pipeline; not used. */
    private Long publishTime;
    private String downloadLink;
    private String connectorClass;
    private List<CapabilityType> capability;
    private String connectorBundleVersionId;
    private String connectorBundleVersionRevision;
    private String connectorVersionId;
    private String connectorVersionRevision;
    /** Set by the manual fill only: the connector has no artifact URL, so no download link is expected. */
    private Boolean artifactUrlless;

    @Override
    public void validate(RequestValidation v) {
        if (v.required("connectorBundle", connectorBundle)) {
            v.maxLength("connectorBundle", connectorBundle, CatalogRules.TEXT_MAX);
        }
        if (!CatalogRules.isBlank(connectorVersion)) {
            CatalogRules.connectorVersion(v, "connectorVersion", connectorVersion);
        }
        CatalogRules.revision(v, "integrationMethodRevision", integrationMethodRevision);
        if (Boolean.TRUE.equals(artifactUrlless)) {
            CatalogRules.link(v, "downloadLink", downloadLink);
        } else if (v.required("downloadLink", downloadLink)) {
            CatalogRules.link(v, "downloadLink", downloadLink);
        }
        if (!CatalogRules.isBlank(connectorClass)) {
            String[] classes = connectorClass.split(",");
            for (int i = 0; i < classes.length; i++) {
                CatalogRules.className(v, "connectorClass[" + i + "]", classes[i].trim());
            }
        }
        v.noNullElements("capability", capability);
        CatalogRules.buildIdentity(v, connectorBundleVersionId, connectorBundleVersionRevision,
                connectorVersionId, connectorVersionRevision);
    }
}
