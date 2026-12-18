/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.configuration;

import com.evolveum.midpoint.integration.catalog.validation.CatalogRules;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidation;
import com.evolveum.midpoint.integration.catalog.validation.ValidatedResponse;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * External documents the frontend links to. Kept in configuration so a moved page is a config
 * change, not a code change.
 */
@ConfigurationProperties(prefix = "catalog.links")
public record LinksProperties(
        String termsOfUse,
        String acceptableUsePolicy,
        String copyrightGuidelines,
        String githubTokenGuide,
        String iamProfileUrl,
        String reportIssueUrl
) implements ValidatedResponse {

    /** Every link is optional; a set one must be absolute, the frontend opens it as is. */
    @Override
    public void validate(RequestValidation v) {
        CatalogRules.link(v, "termsOfUse", termsOfUse);
        CatalogRules.link(v, "acceptableUsePolicy", acceptableUsePolicy);
        CatalogRules.link(v, "copyrightGuidelines", copyrightGuidelines);
        CatalogRules.link(v, "githubTokenGuide", githubTokenGuide);
        CatalogRules.link(v, "iamProfileUrl", iamProfileUrl);
        CatalogRules.link(v, "reportIssueUrl", reportIssueUrl);
    }
}
