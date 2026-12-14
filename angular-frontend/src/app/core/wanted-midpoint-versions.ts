/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { ApplicationsListStateService } from '../services/applications-list-state.service';

/** Where the application page keeps its filters for the session, so its methods' pages can read them. */
export function appDetailFilterKey(appId: string): string {
  return `app-detail-filters:${appId}`;
}

/**
 * The midPoint versions the user narrowed to: the application page's filter, or else the catalog's
 * filter. Empty when neither names one.
 */
export function wantedMidpointVersionIds(appId: string, listState: ApplicationsListStateService): number[] {
  try {
    const raw = sessionStorage.getItem(appDetailFilterKey(appId));
    const own = raw ? JSON.parse(raw)?.filterState?.midpointVersions : null;
    if (Array.isArray(own) && own.length > 0) {
      return own;
    }
  } catch { /* storage unavailable or malformed: no application filter */ }
  return listState.restore()?.filterState.midpointVersions ?? [];
}
