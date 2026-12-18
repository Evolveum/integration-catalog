/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/** Reference rows for validation tests: only what a test adds exists. */
public class FakeReferenceData implements ReferenceData {

    /** midPoint version ids in release order. */
    private final List<Integer> midpointVersions = new ArrayList<>();
    private final Set<Integer> methodTypes = new HashSet<>();
    private final Set<String> methodCapabilities = new HashSet<>();
    private final Set<String> connectorOnlyCapabilities = new HashSet<>();
    private final Set<Long> maintainers = new HashSet<>();
    private final Set<String> organizations = new HashSet<>();
    private final Set<UUID> applications = new HashSet<>();

    public FakeReferenceData midpointVersions(Integer... idsInReleaseOrder) {
        midpointVersions.addAll(List.of(idsInReleaseOrder));
        return this;
    }

    public FakeReferenceData methodTypes(Integer... ids) {
        methodTypes.addAll(List.of(ids));
        return this;
    }

    /** Capabilities a method may state (and a connector too). */
    public FakeReferenceData methodCapabilities(String... names) {
        methodCapabilities.addAll(List.of(names));
        return this;
    }

    public FakeReferenceData connectorOnlyCapabilities(String... names) {
        connectorOnlyCapabilities.addAll(List.of(names));
        return this;
    }

    public FakeReferenceData maintainers(Long... ids) {
        maintainers.addAll(List.of(ids));
        return this;
    }

    public FakeReferenceData organizations(String... names) {
        organizations.addAll(List.of(names));
        return this;
    }

    public FakeReferenceData applications(UUID... ids) {
        applications.addAll(List.of(ids));
        return this;
    }

    /** What validating the request against these rows rejects. */
    public List<InvalidField> errorsOf(ValidatedRequest request) {
        RequestValidation validation = new RequestValidation(this);
        request.validate(validation);
        return validation.errors();
    }

    @Override
    public OptionalInt midpointVersionOrder(int id) {
        int index = midpointVersions.indexOf(id);
        return index < 0 ? OptionalInt.empty() : OptionalInt.of(index);
    }

    @Override
    public boolean integrationMethodTypeExists(int id) {
        return methodTypes.contains(id);
    }

    @Override
    public boolean capabilityExists(String name) {
        return methodCapabilities.contains(name) || connectorOnlyCapabilities.contains(name);
    }

    @Override
    public boolean capabilityOfferedForMethod(String name) {
        return methodCapabilities.contains(name);
    }

    @Override
    public boolean maintainerExists(long id) {
        return maintainers.contains(id);
    }

    @Override
    public boolean organizationExists(String name) {
        return organizations.contains(name);
    }

    @Override
    public boolean applicationExists(UUID id) {
        return applications.contains(id);
    }
}
