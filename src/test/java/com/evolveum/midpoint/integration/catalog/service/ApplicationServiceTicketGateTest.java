/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.dto.SupportTicketDto;
import com.evolveum.midpoint.integration.catalog.repository.IntegrationMethodRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The server-side ticket gate on approve and reject, so a direct POST cannot do what the dialog
 * blocks: a rejected ticket must not let a version be approved, nor a closed one let it be rejected.
 * Every other collaborator is a bare mock; the repository finds no method, so no connector is unbuilt.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicationServiceTicketGateTest {

    private static final UUID METHOD_ID = UUID.randomUUID();
    private static final String REVISION = "1.0";
    private static final String SUPERUSER = "u5";

    @Mock private AuthService authService;
    @Mock private SupportTicketService supportTicketService;
    @Mock private ConnectorUploadService connectorUploadService;
    @Mock private IntegrationMethodRepository integrationMethodRepository;

    @InjectMocks private ApplicationService applicationService;

    @BeforeEach
    void setUp() {
        when(authService.isSuperuser(SUPERUSER)).thenReturn(true);
    }

    private void ticketIs(String status, boolean approvalReady, boolean rejectionReady) {
        when(supportTicketService.getStatusOfWorkPackage(any(), anyString(), anyString())).thenReturn(
                new SupportTicketDto(true, 4242, "http://portal/wp/4242", status, approvalReady, rejectionReady, null));
    }

    @Test
    void aRejectedTicketBlocksTheApproval() {
        ticketIs("Rejected", false, true);

        ResponseStatusException refused = assertThrows(ResponseStatusException.class,
                () -> applicationService.approveIntegrationMethod(METHOD_ID, REVISION, SUPERUSER));

        assertEquals(HttpStatus.CONFLICT, refused.getStatusCode());
        verify(connectorUploadService, never()).approveIntegrationMethod(any(), anyString(), anyString());
    }

    @Test
    void aClosedTicketLetsTheApprovalThrough() {
        ticketIs("Closed", true, false);

        applicationService.approveIntegrationMethod(METHOD_ID, REVISION, SUPERUSER);

        verify(connectorUploadService).approveIntegrationMethod(METHOD_ID, REVISION, SUPERUSER);
    }

    @Test
    void aClosedTicketBlocksTheRejection() {
        ticketIs("Closed", true, false);

        ResponseStatusException refused = assertThrows(ResponseStatusException.class,
                () -> applicationService.rejectIntegrationMethod(METHOD_ID, REVISION, SUPERUSER));

        assertEquals(HttpStatus.CONFLICT, refused.getStatusCode());
        verify(connectorUploadService, never()).rejectIntegrationMethod(any(), anyString(), anyString());
    }

    @Test
    void aRejectedTicketLetsTheRejectionThrough() {
        ticketIs("Rejected", false, true);

        applicationService.rejectIntegrationMethod(METHOD_ID, REVISION, SUPERUSER);

        verify(connectorUploadService).rejectIntegrationMethod(METHOD_ID, REVISION, SUPERUSER);
    }

    @Test
    void anOpenTicketBlocksBoth() {
        ticketIs("New", false, false);

        assertThrows(ResponseStatusException.class,
                () -> applicationService.approveIntegrationMethod(METHOD_ID, REVISION, SUPERUSER));
        assertThrows(ResponseStatusException.class,
                () -> applicationService.rejectIntegrationMethod(METHOD_ID, REVISION, SUPERUSER));
        verify(connectorUploadService, never()).approveIntegrationMethod(any(), anyString(), anyString());
        verify(connectorUploadService, never()).rejectIntegrationMethod(any(), anyString(), anyString());
    }
}
