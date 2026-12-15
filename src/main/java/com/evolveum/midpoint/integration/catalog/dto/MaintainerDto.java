/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;

/**
 * A maintainer as the API returns it. Which of {@code username} and {@code organizationName} is
 * filled follows the category, as on the row itself; requests use {@link MaintainerInputDto}.
 */
public record MaintainerDto(
        Long id,
        String username,
        String organizationName,
        MaintainerType category,
        String label
) {}
