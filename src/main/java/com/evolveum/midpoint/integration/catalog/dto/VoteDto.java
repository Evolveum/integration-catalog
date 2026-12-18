/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import com.evolveum.midpoint.integration.catalog.object.Vote;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;

public record VoteDto(
        Long requestId,  // vote.request_id
        String voter     // vote.voter (username)
) implements ValidatedResponse {

    public static VoteDto from(Vote vote) {
        return new VoteDto(vote.getRequestId(), vote.getVoter());
    }

    @Override
    public void validate(RequestValidation validation) {
        validation.required("requestId", requestId);
        validation.required("voter", voter);
    }
}
