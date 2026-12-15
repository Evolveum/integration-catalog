/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.form;

import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerInputDto;
import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedRequest;

import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * Created by Dominik.
 */
@Getter
@Setter
public class SearchForm implements ValidatedRequest {

    // keyword could be name, displayName, description
    private String keyword;
    private Application.ApplicationLifecycleType lifecycleState;

    private String maintainer;
    private UUID applicationId;

    @Override
    public void validate(RequestValidation v) {
        v.maxLength("keyword", keyword, CatalogRules.TEXT_MAX);
        v.maxLength("maintainer", maintainer, MaintainerInputDto.USERNAME_MAX);
    }
}


