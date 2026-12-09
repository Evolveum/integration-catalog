/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

/**
 * One version of a connector and the midPoint versions it works with. Both bounds are midpoint_version
 * ids, inclusive; null sets no limit.
 */
public record ConnectorVersionMidpointDto(
        String version,              // connector_bundle_version.bundle_version, else connector_version.revision
        Integer midpointMinVersion,  // connector_version.midpoint_minversion
        Integer midpointMaxVersion   // connector_version.midpoint_maxversion
) {}
