/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { ConnectorTag } from './connector-tag.model';

import { Maintainer } from './maintainer.model';

export interface ObjectClassCapability {
  objectName: string;             // conn_version_capability.object_class
  capabilities: string[];         // capability.name items
  resourceWide: boolean;          // conn_version_capability.resource_wide; objectName is then only a label
}

/** One version of a connector and the midPoint versions it works with (midpoint_version ids, inclusive, null = no limit). */
export interface ConnectorVersionMidpoint {
  version: string;                    // connector_bundle_version.bundle_version
  midpointMinVersion: number | null;  // connector_version.midpoint_minversion
  midpointMaxVersion: number | null;  // connector_version.midpoint_maxversion
}

export interface ImplementationListItem {
  id: string;                     // integration_method.id
  connectorId: number | null;     // connector.id (identifies the linked connector for editing)
  name: string;                   // integration_method.display_name
  description: string;            // integration_method.description
  publishedDate: string;          // connector_bundle_version.released_date (null — no direct field yet)
  version: string;                // connector_bundle_version.revision
  displayName: string;            // integration_method.display_name
  maintainer: Maintainer | null;  // connector.maintainer
  maintainerLabel: string | null; // connector.maintainer as label
  licenseType: string;            // connector_bundle.license
  implementationDescription: string; // connector.description
  projectHomepage: string;        // connector_bundle.project_homepage
  branchUrl: string;              // connector_bundle_version.browse_link
  ticketingLink: string;          // connector_bundle.ticketing_link
  buildFramework: string;         // connector_bundle_version.build_framework
  gitCloneUrl: string;            // connector_bundle.git_clone_ulr
  pathToProjectDirectory: string; // connector_bundle_version.path_to_project
  className: string;              // connector.fully_qualified_class_name
  connectorDisplayName: string;   // connector.display_name
  bundleDisplayName: string;      // connector_bundle.display_name (shown as "connector bundle name")
  bundleName: string;             // connector_bundle.bundle_name (technical identity, not shown)
  bundleFramework: string;        // connector_bundle.framework
  commitTag: string;              // connector_bundle_version.commit_tag
  objectClassCapabilities: ObjectClassCapability[]; // conn_version_capability + items
  connectorMinVersion: string | null; // integration_method_connector.connector_minversion
  connectorMaxVersion: string | null; // integration_method_connector.connector_maxversion
  // False once a version has been published from this bundle: the edit form then stops offering the
  // fields that are fixed from that point on (license, git clone URL).
  initialVersion: boolean;
  connectorTags: ConnectorTag[];  // connector_connector_tag + connector_tag
  artifactUrl: string | null;     // connector_bundle_version.artifact_url
  versionMidpointRanges: ConnectorVersionMidpoint[]; // every built version, newest first, with its midPoint range
}
