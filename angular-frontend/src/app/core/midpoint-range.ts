/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { MidpointVersion } from '../models/application-detail.model';
import { ConnectorVersionMidpoint } from '../models/implementation-list-item.model';

/*
 * midPoint version ranges, as the backend reads them (MidpointRanges): two midpoint_version ids, which
 * are numbered in release order; both bounds inclusive, null = no limit on that side.
 */

/** Whether some midPoint version lies in both ranges. */
export function midpointRangesOverlap(minA: number | null, maxA: number | null,
                                      minB: number | null, maxB: number | null): boolean {
  return (maxB == null || minA == null || minA <= maxB) && (maxA == null || minB == null || minB <= maxA);
}

/**
 * Whether a connector may be linked to a method with this range: one of its versions has to work with
 * at least one midPoint version the method supports. A connector the client knows no versions of is
 * left to the backend, which checks it either way.
 */
export function connectorFitsMidpointRange(methodMin: number | null, methodMax: number | null,
                                           versions: ConnectorVersionMidpoint[] | null | undefined): boolean {
  if (!versions || versions.length === 0) {
    return true;
  }
  return versions.some(v => midpointRangesOverlap(methodMin, methodMax, v.midpointMinVersion, v.midpointMaxVersion));
}

/** "4.8 – 4.10", "4.8 or newer", "up to 4.9", or "any midPoint version" for no limit at all. */
export function formatMidpointRange(min: number | null, max: number | null, versions: MidpointVersion[]): string {
  const name = (id: number | null) => id == null ? null : versions.find(v => v.id === id)?.version ?? `#${id}`;
  const from = name(min);
  const to = name(max);
  if (from && to) return from === to ? from : `${from} – ${to}`;
  if (from) return `${from} or newer`;
  if (to) return `up to ${to}`;
  return 'any midPoint version';
}
