/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.IntStream;

import com.evolveum.midpoint.integration.catalog.object.Capability;
import com.evolveum.midpoint.integration.catalog.object.MidpointVersion;
import com.evolveum.midpoint.integration.catalog.repository.ApplicationRepository;
import com.evolveum.midpoint.integration.catalog.repository.CapabilityRepository;
import com.evolveum.midpoint.integration.catalog.repository.IntegrationMethodTypeRepository;
import com.evolveum.midpoint.integration.catalog.repository.MaintainerRepository;
import com.evolveum.midpoint.integration.catalog.repository.MidpointVersionRepository;
import com.evolveum.midpoint.integration.catalog.service.OrganizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CatalogReferenceData implements ReferenceData {

    private final MidpointVersionRepository midpointVersionRepository;
    private final IntegrationMethodTypeRepository integrationMethodTypeRepository;
    private final CapabilityRepository capabilityRepository;
    private final MaintainerRepository maintainerRepository;
    private final OrganizationService organizationService;
    private final ApplicationRepository applicationRepository;

    /** Ordered by the version number, not by id: a release added late still sorts by its number. */
    @Override
    public OptionalInt midpointVersionOrder(int id) {
        List<MidpointVersion> versions = midpointVersionRepository.findAll().stream()
                .sorted(Comparator.comparing(MidpointVersion::getVersion, CatalogReferenceData::compareVersions))
                .toList();
        return IntStream.range(0, versions.size())
                .filter(i -> versions.get(i).getId() == id)
                .findFirst();
    }

    @Override
    public boolean integrationMethodTypeExists(int id) {
        return integrationMethodTypeRepository.existsById(id);
    }

    @Override
    public boolean capabilityExists(String name) {
        return capabilityRepository.findByName(name).isPresent();
    }

    @Override
    public boolean capabilityOfferedForMethod(String name) {
        return capabilityRepository.findByName(name).map(Capability::isOfferedForMethod).orElse(false);
    }

    @Override
    public boolean maintainerExists(long id) {
        return maintainerRepository.existsById(id);
    }

    @Override
    public boolean organizationExists(String name) {
        return organizationService.getOrganizationByName(name) != null;
    }

    @Override
    public boolean applicationExists(UUID id) {
        return applicationRepository.existsById(id);
    }

    /** Dotted numbers compared segment by segment (4.9 before 4.10); anything else sorts last. */
    static int compareVersions(String a, String b) {
        String[] left = a == null ? new String[0] : a.split("\\.");
        String[] right = b == null ? new String[0] : b.split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int l = i < left.length ? number(left[i]) : 0;
            int r = i < right.length ? number(right[i]) : 0;
            if (l != r) {
                return Integer.compare(l, r);
            }
        }
        return 0;
    }

    private static int number(String segment) {
        try {
            return Integer.parseInt(segment.trim());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
