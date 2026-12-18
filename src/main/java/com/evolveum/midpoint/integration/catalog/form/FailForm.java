/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.form;

import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class FailForm implements ValidatedRequest {
    private String errorMessage;
    private String integrationMethodRevision;
    private String connectorBundleVersionId;
    private String connectorBundleVersionRevision;
    private String connectorVersionId;
    private String connectorVersionRevision;

    /** The error message is not limited: refusing a failure report would leave the method in review. */
    @Override
    public void validate(RequestValidation v) {
        CatalogRules.revision(v, "integrationMethodRevision", integrationMethodRevision);
        CatalogRules.buildIdentity(v, connectorBundleVersionId, connectorBundleVersionRevision,
                connectorVersionId, connectorVersionRevision);
    }
}
