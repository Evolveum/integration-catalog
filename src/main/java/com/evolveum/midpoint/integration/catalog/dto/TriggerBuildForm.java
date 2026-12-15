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

@Getter
@Setter
public class TriggerBuildForm implements ValidatedRequest {
    private String integrationMethodRevision;
    private String connectorVersionId;
    private String connectorVersionRevision;

    @Override
    public void validate(RequestValidation v) {
        CatalogRules.revision(v, "integrationMethodRevision", integrationMethodRevision);
        if (v.required("connectorVersionId", connectorVersionId)) {
            v.matches("connectorVersionId", connectorVersionId, CatalogRules.DIGITS, "a number");
        }
        if (v.required("connectorVersionRevision", connectorVersionRevision)) {
            v.maxLength("connectorVersionRevision", connectorVersionRevision, CatalogRules.TEXT_MAX);
        }
    }
}
