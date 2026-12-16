/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

export type MaintainerCategory = 'USER' | 'ORG' | 'EVOLVEUM' | 'COMMUNITY';

export interface Maintainer {
  id: number | null;                // maintainers.id; null until the row is created
  username: string | null;          // maintainers.username (USER only)
  organizationName: string | null;  // organizations.name, the alias (ORG and EVOLVEUM)
  category: MaintainerCategory;     // maintainers.category
  label: string | null;             // what to show for it; the server fills it in
}

/** A maintainer as a request sends it: the server refuses the display label, which is output only. */
export type MaintainerInput = Omit<Maintainer, 'label'>;

export function maintainerInput(maintainer: Maintainer): MaintainerInput;
export function maintainerInput(maintainer: Maintainer | null): MaintainerInput | null;
export function maintainerInput(maintainer: Maintainer | null): MaintainerInput | null {
  if (!maintainer) return null;
  const { id, username, organizationName, category } = maintainer;
  return { id, username, organizationName, category };
}

/** The maintainer of a person, as the maintainer combobox posts one that has no row yet. */
export function userMaintainer(username: string): Maintainer {
  return { id: null, username, organizationName: null, category: 'USER', label: username };
}

/** The maintainer of an organization, named by its alias and shown under its display name. */
export function organizationMaintainer(alias: string, label: string | null): Maintainer {
  return { id: null, username: null, organizationName: alias, category: 'ORG', label: label ?? alias };
}

/** The catalog-wide Community maintainer; the server resolves it to its seeded row. */
export function communityMaintainer(): Maintainer {
  return { id: null, username: null, organizationName: null, category: 'COMMUNITY', label: 'Community' };
}

/** What to show for a maintainer, whatever the server sent. */
export function maintainerLabel(maintainer: Maintainer | null | undefined): string {
  if (!maintainer) return '';
  return maintainer.label
      ?? maintainer.username
      ?? maintainer.organizationName
      ?? (maintainer.category === 'EVOLVEUM' ? 'Evolveum' : 'Community');
}

/** Whether two options stand for the same maintainer, id or not. */
export function sameMaintainer(a: Maintainer | null, b: Maintainer | null): boolean {
  if (!a || !b) return a === b;
  if (a.id !== null && b.id !== null) return a.id === b.id;
  // The Evolveum organization's option has no id and stands for the linked catalog-wide row.
  if (a.organizationName && b.organizationName) {
    return a.organizationName.toLowerCase() === b.organizationName.toLowerCase();
  }
  if (a.category !== b.category) return false;
  const key = (m: Maintainer) => (m.username ?? m.organizationName ?? '').toLowerCase();
  return key(a) === key(b);
}

/** What a maintainer-category filter chip and stat card call the category. */
export const MAINTAINER_CATEGORY_LABELS: Record<MaintainerCategory, string> = {
  USER: 'Individual',
  ORG: 'Organization',
  EVOLVEUM: 'Evolveum',
  COMMUNITY: 'Community'
};

/** One maintainer, the same row or not: its id, else what names it within its category. */
export function maintainerKey(maintainer: Maintainer | null | undefined): string {
  if (!maintainer) return '';
  return maintainer.id !== null
      ? `id:${maintainer.id}`
      : `${maintainer.category}:${maintainer.username ?? maintainer.organizationName ?? ''}`;
}

/**
 * The options of a maintainer filter, one per maintainer and sorted by label; an organization
 * sharing its name with a catalog-wide category (an "Evolveum" organization next to Evolveum)
 * is told apart by the category.
 */
export function maintainerFilterOptions(maintainers: (Maintainer | null | undefined)[]): { value: string; label: string }[] {
  const seen = new Map<string, Maintainer>();
  for (const m of maintainers) {
    if (m) seen.set(maintainerKey(m), m);
  }
  const labelCounts = new Map<string, number>();
  seen.forEach(m => labelCounts.set(maintainerLabel(m), (labelCounts.get(maintainerLabel(m)) ?? 0) + 1));
  return [...seen.entries()]
    .map(([value, m]) => {
      const label = maintainerLabel(m);
      return {
        value,
        label: (labelCounts.get(label) ?? 0) > 1
            ? `${label} (${MAINTAINER_CATEGORY_LABELS[m.category].toLowerCase()})`
            : label
      };
    })
    .sort((a, b) => a.label.localeCompare(b.label));
}
