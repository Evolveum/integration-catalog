/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { Maintainer } from './maintainer.model';

import { ConnectorTag } from './connector-tag.model';
import { SupportTier } from '../core/support-tier';

/** One published integration method in the support-tier overview. */
export interface IntegrationMethodTier {
  applicationId: string;          // application.id
  applicationName: string;        // application.display_name
  methodId: string;               // integration_method.id
  revision: string;               // integration_method.revision
  methodName: string;             // integration_method.display_name
  supportTier: SupportTier | null; // supp_tier_* connector tag of the latest tiered connector, null = not tiered
  hasConnectorBundle: boolean;     // false = no connector to hold a tier, so it cannot be set
}

export interface MidpointVersion {
  id: number;           // midpoint_version.id
  version: string;      // midpoint_version.version
  versionName: string;  // midpoint_version.version_name
  isCurrent: boolean;   // midpoint_version.is_current
}

export interface CountryOfOrigin {
  id: number;           // country_of_origin.id
  name: string;         // country_of_origin.name
  displayName: string;  // country_of_origin.display_name
}

export interface ApplicationTag {
  id: number;             // application_tag.id
  name: string;           // application_tag.name
  displayName: string;    // application_tag.display_name
  tagType: string | null; // application_tag.tag_type
}

export interface IntegrationMethod {
  id: string;                              // integration_method.id
  description: string | null;              // integration_method.description
  implementationTags: string[] | null;     // integration_method_type.name
  capabilities: string[] | null;           // capability.name via integration_method_capability
  connectorVersion: string | null;         // connector_bundle_version.bundle_version
  systemVersion: string | null;            // integration_method.system_version
  releasedDate: string | null;             // connector_bundle_version.released_date
  author: string | null;                   // connector.author
  maintainer: Maintainer | null;           // integration_method.maintainer
  maintainerLabel: string | null;          // integration_method.maintainer as label
  lifecycleState: string | null;           // integration_method.lifecycle_state
  downloadLink: string | null;             // generated download URL
  framework: string | null;               // connector_bundle.framework
  errorMessage: string | null;             // integration_method.error_message
  downloadCount: number | null;            // computed: count of download rows
  midpointMinVersionId: number | null;     // integration_method.midpoint_min_version_id (FK → midpoint_version.id)
  midpointMaxVersionId: number | null;     // integration_method.midpoint_max_version_id (FK → midpoint_version.id)
  appMinVersion: string | null;            // integration_method.app_minversion (free text)
  appMaxVersion: string | null;            // integration_method.app_maxversion (free text)
  connectorDisplayName: string | null;     // connector.display_name
  integMethodTypes: string[] | null;       // integration_method_type.name
  objectClassCapabilities: IntegrationMethodObjectCapabilities[] | null; // every offered capability with its state
  revision: string | null;                // integration_method.revision
  displayName: string | null;             // integration_method.display_name
  limitations: string | null;            // integration_method.limitations
  tutorial: string | null;               // integration_method.tutorial
  filePath: string | null;               // integration_method.file_path
  reviewedBy: string | null;             // integration_method.reviewed_by (set at start-review, kept on approve/reject)
  createdAt: string | null;              // integration_method.created_at (submitted-for-review date)
  updated: string | null;                // integration_method.updated (= review start date while REVIEWING)
  connectors: IncludedConnector[] | null; // connectors linked via integration_method_connector
  supportTicketId: number | null;        // integration_method.support_ticket_id, only sent to those allowed to see it
  supportTicketUrl: string | null;       // built from supportTicketId by the backend
  supportTier: SupportTier | null;       // supp_tier_* connector tag of the latest tiered connector, null = not tiered
  hasConnectorBundle: boolean;           // false = no connector to hold a tier, so it cannot be set
  supportedMidpointVersionIds: number[]; // midpoint_version.id the method runs on: in its range, and every connector has a version for it
  connectorVersionByMidpoint: Record<string, string>; // connectorVersion as it is on each of those midPoint versions
}

export interface ObjectClassCapability {
  objectName: string;     // object_class_capabilities.object_name
  capabilities: string[]; // capability.name items
  resourceWide: boolean;  // resource_wide; objectName is then only a label
}

/** Whether an integration method supports a capability on an object; UNKNOWN means nobody determined it. */
export type CapabilityState = 'YES' | 'NO' | 'UNKNOWN';

export interface CapabilityStateEntry {
  name: string;           // capability.name
  state: CapabilityState; // integration_method_capability_item.state
}

export interface IntegrationMethodObjectCapabilities {
  objectClass: string;                 // integration_method_capability.object_class
  capabilities: CapabilityStateEntry[]; // integration_method_capability_item
}

export interface IncludedConnector {
  className: string | null;    // connector.fully_qualified_class_name
  displayName: string | null;  // connector.display_name
  version: string | null;      // connector_bundle_version.bundle_version of the current version
  description: string | null;  // connector.description
  tags: ConnectorTag[];        // connector_connector_tag + connector_tag
  versionByMidpoint: Record<string, string>; // midpoint_version.id -> the version used on that midPoint
}

export interface ApplicationDetail {
  id: string;                               // application.id
  displayName: string;                      // application.display_name
  description: string;                      // application.description
  logoPath: string | null;                  // application.logo_path
  lifecycleState: string;                   // application.lifecycle_state
  updated: string | null;                   // application.updated
  createdAt: string | null;                 // application.created_at
  capabilities: string[] | null;            // capability.name via integration_method_capability
  requester: string | null;                 // request.requester
  origins: CountryOfOrigin[] | null;        // country_of_origin via application_origin
  categories: ApplicationTag[] | null;      // application_tag (CATEGORY) via application_application_tag
  tags: ApplicationTag[] | null;            // application_tag via application_application_tag
  integrationMethods: IntegrationMethod[] | null; // integration_method
  requestId: number | null;                 // request.id
  voteCount: number | null;                 // computed: count of vote rows
  integrationNeed: string | null;           // request.integration_need
  requestedIntegrationMethodType: string | null; // integration_method_type.display_name via request
  frameworks: string[] | null;              // connector_bundle.framework
  objectClassCapabilities: ObjectClassCapability[] | null; // object_class_capabilities
}

export function hasLogoDetail(app: ApplicationDetail): boolean {
  return !!app.logoPath;
}
