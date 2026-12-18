/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.SupportTier;

import java.util.UUID;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;

/** One published integration method in the support-tier overview. */
public record IntegrationMethodTierDto(
        UUID applicationId,       // application.id
        String applicationName,   // application.display_name
        UUID methodId,            // integration_method.id
        String revision,          // integration_method.revision
        String methodName,        // integration_method.display_name
        SupportTier supportTier,  // supp_tier_* connector tag of the latest tiered connector, null = not tiered
        boolean hasConnectorBundle // false = no connector to hold a tier, so it cannot be set
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("applicationId", applicationId);
        v.required("methodId", methodId);
        CatalogRules.revision(v, "revision", revision);
    }
}
