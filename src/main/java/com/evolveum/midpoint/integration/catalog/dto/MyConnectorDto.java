/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.object.LifecycleType;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * A connector the caller maintains, with its versions, as the My connectors page lists it.
 *
 * @param versions newest first
 */
public record MyConnectorDto(
        Integer id,
        String displayName,
        MaintainerDto maintainer,
        List<ConnectorTagDto> tags, // sorted by display name; supp_tier_* ones hold the support tier
        List<Version> versions
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("id", id);
        v.nested("maintainer", maintainer);
        v.each("tags", tags);
        v.each("versions", versions);
    }

    /**
     * @param version the "Connector version" given when the connector was added (bundle version)
     * @param usedBy the method revisions linking this version
     */
    public record Version(
            String version,
            String author,
            LocalDate uploaded,
            String lifecycleState,
            List<Usage> usedBy
    ) implements ValidatedResponse {

        @Override
        public void validate(RequestValidation v) {
            CatalogRules.connectorVersion(v, "version", version);
            v.oneOf("lifecycleState", lifecycleState, LifecycleType.class);
            v.each("usedBy", usedBy);
        }
    }

    public record Usage(
            UUID applicationId,
            String applicationDisplayName,
            UUID integrationMethodId,
            String revision,
            String displayName
    ) implements ValidatedResponse {

        @Override
        public void validate(RequestValidation v) {
            v.required("applicationId", applicationId);
            v.required("integrationMethodId", integrationMethodId);
            CatalogRules.revision(v, "revision", revision);
        }
    }
}
