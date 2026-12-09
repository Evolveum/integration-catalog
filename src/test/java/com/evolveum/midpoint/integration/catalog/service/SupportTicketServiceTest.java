/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.configuration.OpenProjectProperties;
import com.evolveum.midpoint.integration.catalog.dto.SupportTicketDto;
import com.evolveum.midpoint.integration.catalog.integration.OpenProjectClient;
import com.evolveum.midpoint.integration.catalog.object.IntegrationMethod;
import com.evolveum.midpoint.integration.catalog.repository.IntegrationMethodRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Which work package statuses unlock an approval and which a rejection. OpenProject counts both
 * "Closed" and "Rejected" as closed, so a rejected ticket must not unlock the approval (task 12675).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SupportTicketServiceTest {

    private static final UUID METHOD_ID = UUID.randomUUID();
    private static final String REVISION = "1.0";
    private static final int WORK_PACKAGE = 4242;

    @Mock private IntegrationMethodRepository integrationMethodRepository;
    @Mock private OpenProjectClient openProjectClient;
    @Mock private AuthService authService;

    private SupportTicketService service;

    @BeforeEach
    void setUp() {
        service = serviceFor(portal(true));
        IntegrationMethod method = new IntegrationMethod();
        method.setId(METHOD_ID);
        method.setRevision(REVISION);
        method.setSupportTicketId(WORK_PACKAGE);
        when(integrationMethodRepository.findById(any())).thenReturn(Optional.of(method));
        when(authService.canEdit(anyString(), any(), any(), any())).thenReturn(true);
    }

    private SupportTicketService serviceFor(OpenProjectProperties properties) {
        return new SupportTicketService(integrationMethodRepository, openProjectClient, properties, authService);
    }

    /** The statuses as application.properties configures them. */
    private static OpenProjectProperties portal(boolean enabled) {
        return new OpenProjectProperties("http://portal", "key", "project", 1, List.of(), false, List.of(), enabled,
                Duration.ofSeconds(15), List.of("Closed"), List.of("Rejected"));
    }

    private SupportTicketDto ticketWithStatus(String name, boolean closed) throws Exception {
        when(openProjectClient.readStatus(WORK_PACKAGE))
                .thenReturn(Optional.of(new OpenProjectClient.WorkPackageStatus(name, closed)));
        return service.getStatusOfWorkPackage(METHOD_ID, REVISION, "u5");
    }

    @Test
    void aRejectedTicketUnlocksTheRejectionButNotTheApproval() throws Exception {
        SupportTicketDto ticket = ticketWithStatus("Rejected", true);

        assertFalse(ticket.approvalReady());
        assertTrue(ticket.rejectionReady());
        assertEquals("Rejected", ticket.status());
    }

    @Test
    void aClosedTicketUnlocksTheApprovalButNotTheRejection() throws Exception {
        SupportTicketDto ticket = ticketWithStatus("Closed", true);

        assertTrue(ticket.approvalReady());
        assertFalse(ticket.rejectionReady());
    }

    /** OpenProject's own "closed" flag decides nothing; another closed status is not on either list. */
    @ParameterizedTest
    @ValueSource(strings = {"New", "In progress", "On hold", "Duplicate"})
    void anyOtherStatusUnlocksNeither(String status) throws Exception {
        SupportTicketDto ticket = ticketWithStatus(status, "Duplicate".equals(status));

        assertFalse(ticket.approvalReady());
        assertFalse(ticket.rejectionReady());
    }

    @Test
    void statusNamesMatchIgnoringCaseAndSurroundingSpaces() throws Exception {
        assertTrue(ticketWithStatus(" closed ", true).approvalReady());
        assertTrue(ticketWithStatus("REJECTED", true).rejectionReady());
    }

    @Test
    void aWorkPackageThePortalNoLongerHasUnlocksNeither() throws Exception {
        when(openProjectClient.readStatus(WORK_PACKAGE)).thenReturn(Optional.empty());

        SupportTicketDto ticket = service.getStatusOfWorkPackage(METHOD_ID, REVISION, "u5");

        assertFalse(ticket.approvalReady());
        assertFalse(ticket.rejectionReady());
        assertNotNull(ticket.error());
    }

    @Test
    void anUnreachablePortalUnlocksNeither() throws Exception {
        when(openProjectClient.readStatus(WORK_PACKAGE)).thenThrow(new IOException("portal down"));

        SupportTicketDto ticket = service.getStatusOfWorkPackage(METHOD_ID, REVISION, "u5");

        assertFalse(ticket.approvalReady());
        assertFalse(ticket.rejectionReady());
        assertNotNull(ticket.error());
    }

    /** With the portal off there is no ticket to wait for, so both actions stay available. */
    @Test
    void aDisabledPortalUnlocksBoth() {
        service = serviceFor(portal(false));

        SupportTicketDto ticket = service.getStatusOfWorkPackage(METHOD_ID, REVISION, "u5");

        assertTrue(ticket.approvalReady());
        assertTrue(ticket.rejectionReady());
    }

    /** Nothing configured is an empty allow-list: no status unlocks anything. */
    @Test
    void noConfiguredStatusesUnlockNothing() throws Exception {
        service = serviceFor(new OpenProjectProperties("http://portal", "key", "project", 1, List.of(), false,
                List.of(), true, Duration.ofSeconds(15), null, null));

        SupportTicketDto ticket = ticketWithStatus("Closed", true);

        assertFalse(ticket.approvalReady());
        assertFalse(ticket.rejectionReady());
    }
}
