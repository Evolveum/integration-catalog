/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.SupportTier;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/** Body of {@code PUT /api/all-connectors/{id}/tags}: the superuser-set tags of a connector. */
public record ConnectorTagsDto(
        SupportTier tier,  // null removes it
        Boolean obsolete
) implements ValidatedRequest {

    @Override
    public void validate(RequestValidation v) {
        v.required("obsolete", obsolete);
    }
}
