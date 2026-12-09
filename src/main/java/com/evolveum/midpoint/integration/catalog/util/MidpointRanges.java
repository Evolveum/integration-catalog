/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */
package com.evolveum.midpoint.integration.catalog.util;

import com.evolveum.midpoint.integration.catalog.object.ConnectorVersion;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The midPoint versions an integration method or a connector version works with. A range is two ids
 * into midpoint_version, which are numbered in release order; both bounds are inclusive and a null
 * bound sets no limit on that side.
 */
public final class MidpointRanges {

    private MidpointRanges() {
    }

    public static boolean covers(Integer min, Integer max, int midpointVersionId) {
        return (min == null || min <= midpointVersionId) && (max == null || max >= midpointVersionId);
    }

    public static boolean covers(ConnectorVersion cv, int midpointVersionId) {
        return covers(cv.getMidpointMinVersionId(), cv.getMidpointMaxVersionId(), midpointVersionId);
    }

    /** Whether some midPoint version lies in both ranges. */
    public static boolean overlap(Integer minA, Integer maxA, Integer minB, Integer maxB) {
        return (maxB == null || minA == null || minA <= maxB) && (maxA == null || minB == null || minB <= maxA);
    }

    /** Refuses a range whose end comes before its start. */
    public static void requireOrdered(Integer min, Integer max) {
        if (min != null && max != null && min > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The supported midPoint version range ends before it starts.");
        }
    }
}
