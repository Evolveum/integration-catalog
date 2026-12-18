/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.OptionalInt;
import java.util.UUID;

/**
 * What a request's ids and names are checked against: the catalog's own reference rows.
 * {@link CatalogReferenceData} reads them from the database; tests supply their own.
 */
public interface ReferenceData {

    /** For checks that need no lookups; any lookup fails loudly. */
    ReferenceData NONE = new ReferenceData() {
        @Override
        public OptionalInt midpointVersionOrder(int id) {
            throw unavailable();
        }

        @Override
        public boolean integrationMethodTypeExists(int id) {
            throw unavailable();
        }

        @Override
        public boolean capabilityExists(String name) {
            throw unavailable();
        }

        @Override
        public boolean capabilityOfferedForMethod(String name) {
            throw unavailable();
        }

        @Override
        public boolean maintainerExists(long id) {
            throw unavailable();
        }

        @Override
        public boolean organizationExists(String name) {
            throw unavailable();
        }

        @Override
        public boolean applicationExists(UUID id) {
            throw unavailable();
        }

        private IllegalStateException unavailable() {
            return new IllegalStateException("No reference data to validate against");
        }
    };

    /** The position of the midPoint version in release order, empty when there is no such version. */
    OptionalInt midpointVersionOrder(int id);

    boolean integrationMethodTypeExists(int id);

    boolean capabilityExists(String name);

    /** A capability an integration method may state (the method capability picker offers it). */
    boolean capabilityOfferedForMethod(String name);

    boolean maintainerExists(long id);

    /** Looked up the same way OwnershipService resolves {@code MaintainerInputDto.organizationName}. */
    boolean organizationExists(String name);

    boolean applicationExists(UUID id);
}
