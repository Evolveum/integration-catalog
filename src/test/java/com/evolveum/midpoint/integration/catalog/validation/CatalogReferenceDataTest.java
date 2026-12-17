/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

import com.evolveum.midpoint.integration.catalog.object.MidpointVersion;
import com.evolveum.midpoint.integration.catalog.repository.MidpointVersionRepository;

class CatalogReferenceDataTest {

    @Test
    void versionsCompareSegmentBySegment() {
        assertThat(CatalogReferenceData.compareVersions("4.9", "4.10")).isNegative();
        assertThat(CatalogReferenceData.compareVersions("4.10", "4.9")).isPositive();
        assertThat(CatalogReferenceData.compareVersions("4.8", "4.8.0")).isZero();
    }

    @Test
    void nonNumericSegmentsSortLast() {
        assertThat(CatalogReferenceData.compareVersions("4.x", "4.99")).isPositive();
    }

    /** Ids are not in release order: 4.10 was added before 4.9 here. */
    @Test
    void midpointVersionsAreOrderedByTheirNumberNotTheirId() {
        MidpointVersionRepository repository = mock(MidpointVersionRepository.class);
        when(repository.findAll()).thenReturn(List.of(
                version(1, "4.8"), version(2, "4.10"), version(3, "4.9")));
        CatalogReferenceData referenceData = new CatalogReferenceData(repository, null, null, null, null, null);

        assertThat(referenceData.midpointVersionOrder(1)).isEqualTo(OptionalInt.of(0));
        assertThat(referenceData.midpointVersionOrder(3)).isEqualTo(OptionalInt.of(1));
        assertThat(referenceData.midpointVersionOrder(2)).isEqualTo(OptionalInt.of(2));
        assertThat(referenceData.midpointVersionOrder(655)).isEmpty();
    }

    private static MidpointVersion version(int id, String number) {
        return new MidpointVersion().setId(id).setVersion(number);
    }
}
