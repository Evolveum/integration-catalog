/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.object.ObjectClassCapabilities;
import com.evolveum.midpoint.integration.catalog.object.Request;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

/**
 * An application request. Replaces the Request entity as a response, which sent the whole
 * Application row; the votes stay, so it is visible who voted.
 */
public record RequestDto(
        Long id,                                    // request.id
        UUID applicationId,                         // request.application_id
        String applicationDisplayName,              // application.display_name
        String requester,                           // request.requester
        boolean collab,                             // request.collab
        String baseUrl,                             // request.base_url
        String systemVersion,                       // request.system_version
        String integrationNeed,                     // request.integration_need
        IntegrationMethodTypeDto integrationMethodType, // request.integration_method_type_id
        List<ObjectClass> objectClassCapabilities,  // object_class_capabilities
        List<VoteDto> votes,                        // vote
        long votesCount                             // computed: count of vote rows
) implements ValidatedResponse {

    /** The capabilities asked of one object class, by state (change 19). */
    public record ObjectClass(
            String objectName,
            boolean resourceWide,
            List<String> capabilities,             // state YES
            List<String> unsupportedCapabilities,  // state NO
            List<String> unknownCapabilities       // state UNKNOWN
    ) implements ValidatedResponse {

        static ObjectClass from(ObjectClassCapabilities occ) {
            return new ObjectClass(occ.getObjectName(), occ.isResourceWide(),
                    names(occ.getCapabilities()), names(occ.getUnsupportedCapabilities()),
                    names(occ.getUnknownCapabilities()));
        }

        private static List<String> names(Enum<?>[] values) {
            return values == null ? List.of() : Arrays.stream(values).map(Enum::name).toList();
        }

        @Override
        public void validate(RequestValidation validation) {
            validation.required("objectName", objectName);
            validation.noNullElements("capabilities", capabilities);
            validation.noNullElements("unsupportedCapabilities", unsupportedCapabilities);
            validation.noNullElements("unknownCapabilities", unknownCapabilities);
        }
    }

    public static RequestDto from(Request request) {
        Application application = request.getApplication();
        List<VoteDto> votes = request.getVotes() == null ? List.of()
                : request.getVotes().stream().map(VoteDto::from).toList();
        return new RequestDto(
                request.getId(),
                application != null ? application.getId() : null,
                application != null ? application.getDisplayName() : null,
                request.getRequester(),
                request.isCollab(),
                request.getBaseUrl(),
                request.getSystemVersion(),
                request.getIntegrationNeed(),
                request.getIntegrationMethodType() != null
                        ? IntegrationMethodTypeDto.from(request.getIntegrationMethodType()) : null,
                request.getObjectClassCapabilities() == null ? List.of()
                        : request.getObjectClassCapabilities().stream().map(ObjectClass::from).toList(),
                votes,
                votes.size());
    }

    @Override
    public void validate(RequestValidation validation) {
        validation.required("id", id);
        validation.required("applicationId", applicationId);
        validation.required("requester", requester);
        validation.nested("integrationMethodType", integrationMethodType);
        validation.each("objectClassCapabilities", objectClassCapabilities);
        validation.each("votes", votes);
        if (votes != null && votesCount != votes.size()) {
            validation.reject("votesCount", "Must equal the number of votes.");
        }
    }
}
