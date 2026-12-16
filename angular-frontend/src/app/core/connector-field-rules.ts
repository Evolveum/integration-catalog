/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

/*
 * Formats of connector fields, mirroring validation/CatalogRules on the backend, which refuses
 * anything else. Each check passes an empty value: whether a field is required is the form's call.
 */

/** Starts with a number: 2.4, 1.0.0, 1.5.2.0-SNAPSHOT. */
const CONNECTOR_VERSION = /^\d+[0-9A-Za-z.+_-]*$/;
export const CONNECTOR_VERSION_MAX = 64;
const CLASS_NAME = /^[A-Za-z_$][\w$]*(\.[A-Za-z_$][\w$]*)+$/;
const GIT_URL = /^\S+\.git$/;
const HTTP_URL = /^https?:\/\/\S+$/;

export function isConnectorVersionInvalid(value: string | null | undefined): boolean {
  const v = value?.trim();
  return !!v && (v.length > CONNECTOR_VERSION_MAX || !CONNECTOR_VERSION.test(v));
}

export function isClassNameInvalid(value: string | null | undefined): boolean {
  const v = value?.trim();
  return !!v && !CLASS_NAME.test(v);
}

export function isGitUrlInvalid(value: string | null | undefined): boolean {
  const v = value?.trim();
  return !!v && !GIT_URL.test(v);
}

export function isHttpLinkInvalid(value: string | null | undefined): boolean {
  const v = value?.trim();
  return !!v && !HTTP_URL.test(v);
}

/** A version range the backend accepts: plain dotted numbers must not run backwards. */
export function isVersionRangeReversed(from: string | null | undefined, to: string | null | undefined): boolean {
  const a = from?.trim();
  const b = to?.trim();
  if (!a || !b || !/^\d+(\.\d+)*$/.test(a) || !/^\d+(\.\d+)*$/.test(b)) return false;
  const left = a.split('.').map(Number);
  const right = b.split('.').map(Number);
  for (let i = 0; i < Math.max(left.length, right.length); i++) {
    const diff = (left[i] ?? 0) - (right[i] ?? 0);
    if (diff !== 0) return diff > 0;
  }
  return false;
}
