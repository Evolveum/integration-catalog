/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.evolveum.midpoint.integration.catalog.object.CapabilityState;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

/**
 * The capabilities of one object of an integration method, each with its state. Connectors keep
 * {@link IntegrationMethodCapabilityGroupDto}, which lists supported capabilities only.
 * <p>
 * The object class length is checked by the request that holds the list: the columns differ.
 */
public record IntegrationMethodObjectCapabilitiesDto(
        String objectClass,                                       // integration_method_capability.object_class
        List<IntegrationMethodCapabilityStateDto> capabilities    // integration_method_capability_item
) implements ValidatedRequest {

    /** An object is only worth stating when it supports something. */
    @Override
    public void validate(RequestValidation v) {
        v.required("objectClass", objectClass);
        if (!v.requiredNonEmpty("capabilities", capabilities)) {
            return;
        }
        Set<String> seen = new HashSet<>();
        boolean anyYes = false;
        for (int i = 0; i < capabilities.size(); i++) {
            String field = "capabilities[" + i + "]";
            IntegrationMethodCapabilityStateDto capability = capabilities.get(i);
            if (capability == null) {
                v.reject(field, "Must not be null.");
                continue;
            }
            v.required(field + ".state", capability.state());
            anyYes |= capability.state() == CapabilityState.YES;
            if (!v.required(field + ".name", capability.name())) {
                continue;
            }
            if (!seen.add(capability.name())) {
                v.reject(field + ".name", "Listed twice.");
            } else if (!v.referenceData().capabilityOfferedForMethod(capability.name())) {
                v.reject(field + ".name", "Unknown capability.");
            }
        }
        if (!anyYes) {
            v.reject("capabilities", "At least one capability must be marked YES.");
        }
    }
}
