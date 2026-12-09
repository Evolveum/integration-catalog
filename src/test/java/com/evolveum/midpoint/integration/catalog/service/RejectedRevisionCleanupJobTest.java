/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.object.IntegrationMethod;
import com.evolveum.midpoint.integration.catalog.object.LifecycleType;
import com.evolveum.midpoint.integration.catalog.repository.IntegrationMethodRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The job's own part of the cleanup: the cutoff it computes from the retention, and that one
 * revision failing to delete doesn't keep the others. What a purge deletes is covered by
 * RejectedRevisionCleanupIntegrationTest.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RejectedRevisionCleanupJobTest {

    @Mock private IntegrationMethodRepository integrationMethodRepository;
    @Mock private ConnectorUploadService connectorUploadService;

    private RejectedRevisionCleanupJob job;

    @BeforeEach
    void setUp() {
        job = new RejectedRevisionCleanupJob(integrationMethodRepository, connectorUploadService);
        retentionDays(90);
    }

    private void retentionDays(int days) {
        ReflectionTestUtils.setField(job, "retentionDays", days);
    }

    private void expired(IntegrationMethod... methods) {
        when(integrationMethodRepository.findByLifecycleStateAndUpdatedBefore(eq(LifecycleType.REJECTED), any()))
                .thenReturn(List.of(methods));
    }

    private static IntegrationMethod method() {
        IntegrationMethod method = new IntegrationMethod();
        method.setId(UUID.randomUUID());
        method.setRevision("1.0");
        return method;
    }

    @Test
    void looksForRejectionsOlderThanTheRetentionAndPurgesWithTheSameCutoff() {
        retentionDays(30);
        IntegrationMethod method = method();
        expired(method);
        when(connectorUploadService.purgeRejectedIntegrationMethod(any(), any(), any())).thenReturn(true);
        LocalDateTime before = LocalDateTime.now().minusDays(30);

        job.purgeExpiredRejections();

        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(integrationMethodRepository).findByLifecycleStateAndUpdatedBefore(eq(LifecycleType.REJECTED), cutoff.capture());
        Duration drift = Duration.between(before, cutoff.getValue());
        assertTrue(!drift.isNegative() && drift.compareTo(Duration.ofMinutes(1)) < 0, "cutoff " + cutoff.getValue());
        // The purge re-checks against the same instant, so a revision can't qualify for one and not the other.
        verify(connectorUploadService).purgeRejectedIntegrationMethod(method.getId(), "1.0", cutoff.getValue());
    }

    @Test
    void countsOnlyTheRevisionsActuallyDeleted() {
        IntegrationMethod deleted = method();
        IntegrationMethod resubmittedMeanwhile = method();
        expired(deleted, resubmittedMeanwhile);
        when(connectorUploadService.purgeRejectedIntegrationMethod(eq(deleted.getId()), any(), any())).thenReturn(true);
        when(connectorUploadService.purgeRejectedIntegrationMethod(eq(resubmittedMeanwhile.getId()), any(), any())).thenReturn(false);

        assertEquals(1, job.purgeExpiredRejections());
    }

    @Test
    void oneFailedDeletionDoesNotKeepTheRest() {
        IntegrationMethod failing = method();
        IntegrationMethod next = method();
        expired(failing, next);
        when(connectorUploadService.purgeRejectedIntegrationMethod(eq(failing.getId()), any(), any()))
                .thenThrow(new IllegalStateException("constraint violation"));
        when(connectorUploadService.purgeRejectedIntegrationMethod(eq(next.getId()), any(), any())).thenReturn(true);

        assertEquals(1, job.purgeExpiredRejections());
        verify(connectorUploadService).purgeRejectedIntegrationMethod(eq(next.getId()), any(), any());
    }

    @Test
    void nothingExpiredDeletesNothing() {
        expired();

        assertEquals(0, job.purgeExpiredRejections());
        verify(connectorUploadService, never()).purgeRejectedIntegrationMethod(any(), any(), any());
    }
}
