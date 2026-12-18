/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.object.LifecycleType;

/**
 * One revision of an integration method the caller maintains, as the My integration methods page
 * lists it.
 *
 * @param createdAt the original submission date, shared by all revisions
 * @param updated last change; the review start date while REVIEWING
 * @param updatedAt the same moment with its time, for how long a revision has waited
 * @param supportTicketUrl null when the support portal is not configured
 */
public record MyIntegrationMethodDto(
        UUID applicationId,
        String applicationDisplayName,
        boolean applicationHasLogo,
        UUID id,
        String revision,
        String displayName,
        String connectorDisplayName,
        String lifecycleState,
        LocalDate createdAt,
        LocalDate updated,
        LocalDateTime updatedAt,
        String author,
        Integer supportTicketId,
        String supportTicketUrl,
        MaintainerDto maintainer
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("applicationId", applicationId);
        v.required("id", id);
        CatalogRules.revision(v, "revision", revision);
        v.required("displayName", displayName);
        v.oneOf("lifecycleState", lifecycleState, LifecycleType.class);
        v.notNegative("supportTicketId", supportTicketId);
        v.nested("maintainer", maintainer);
    }
}
