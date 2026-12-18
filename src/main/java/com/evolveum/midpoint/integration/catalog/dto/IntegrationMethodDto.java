/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.SupportTier;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;
import com.evolveum.midpoint.integration.catalog.object.LifecycleType;

public record IntegrationMethodDto(
        UUID id,                                                    // integration_method.id
        String description,                                         // integration_method.description
        String limitations,                                         // integration_method.limitations
        List<String> implementationTags,                            // integration_method_type.name
        List<String> capabilities,                                  // capability.name via integration_method_capability, YES only
        List<IntegrationMethodObjectCapabilitiesDto> objectClassCapabilities, // integration_method_capability + items, every state
        String connectorVersion,                                    // connector_bundle_version.bundle_version
        String systemVersion,                                       // integration_method.system_version
        LocalDate releasedDate,                                     // connector_bundle_version.created_at
        String author,                                              // connector.author
        String lifecycleState,                                      // integration_method.lifecycle_state
        String downloadLink,                                        // generated download URL
        String framework,                                           // connector_bundle.framework
        String errorMessage,                                        // integration_method.error_message
        Long downloadCount,                                         // computed: count of download rows
        Integer midpointMinVersionId,                               // integration_method.midpoint_min_version_id (FK → midpoint_version.id)
        Integer midpointMaxVersionId,                               // integration_method.midpoint_max_version_id (FK → midpoint_version.id)
        String appMinVersion,                                       // integration_method.app_minversion (free text)
        String appMaxVersion,                                       // integration_method.app_maxversion (free text)
        String connectorDisplayName,                                // connector.display_name
        List<String> integMethodTypes,                              // integration_method_type.name
        String revision,                                            // integration_method.revision
        String displayName,                                         // integration_method.display_name
        String tutorial,                                            // integration_method.tutorial
        String filePath,                                            // integration_method.file_path
        String reviewedBy,                                          // integration_method.reviewed_by
        MaintainerDto maintainer,                                   // integration_method.maintainer
        String maintainerLabel,                                     // integration_method.maintainer as label
        LocalDate createdAt,                                        // integration_method.created_at
        LocalDate updated,                                          // integration_method.updated (= review start date while REVIEWING)
        List<IncludedConnectorDto> connectors,                      // connectors linked via integration_method_connector
        Integer supportTicketId,                                    // integration_method.support_ticket_id, only for those allowed to see it
        String supportTicketUrl,                                    // generated from supportTicketId
        SupportTier supportTier,                                    // supp_tier_* connector tag of the latest tiered connector, null = not tiered
        boolean hasConnectorBundle                                  // false = no connector to hold a tier, so it cannot be set
) implements ValidatedResponse {

    @Override
    public void validate(RequestValidation v) {
        v.required("id", id);
        CatalogRules.revision(v, "revision", revision);
        v.required("displayName", displayName);
        v.noNullElements("implementationTags", implementationTags);
        v.noNullElements("capabilities", capabilities);
        checkObjectClassCapabilities(v);
        CatalogRules.connectorVersion(v, "connectorVersion", connectorVersion);
        v.oneOf("lifecycleState", lifecycleState, LifecycleType.class);
        v.oneOf("framework", framework, ConnectorBundle.FrameworkType.class);
        v.notNegative("downloadCount", downloadCount);
        v.noNullElements("integMethodTypes", integMethodTypes);
        v.nested("maintainer", maintainer);
        v.each("connectors", connectors);
        v.notNegative("supportTicketId", supportTicketId);
    }

    /**
     * Checked here, not through the element's own validate(): that one is the request rule, which
     * needs lookups and wants a YES in every object.
     */
    private void checkObjectClassCapabilities(RequestValidation v) {
        if (objectClassCapabilities == null) {
            return;
        }
        for (int i = 0; i < objectClassCapabilities.size(); i++) {
            String field = "objectClassCapabilities[" + i + "]";
            IntegrationMethodObjectCapabilitiesDto object = objectClassCapabilities.get(i);
            if (object == null) {
                v.reject(field, "Must not be null.");
                continue;
            }
            v.required(field + ".objectClass", object.objectClass());
            List<IntegrationMethodCapabilityStateDto> states = object.capabilities();
            for (int j = 0; states != null && j < states.size(); j++) {
                String stateField = field + ".capabilities[" + j + "]";
                IntegrationMethodCapabilityStateDto state = states.get(j);
                if (state == null) {
                    v.reject(stateField, "Must not be null.");
                } else {
                    v.required(stateField + ".name", state.name());
                    v.required(stateField + ".state", state.state());
                }
            }
        }
    }
}
