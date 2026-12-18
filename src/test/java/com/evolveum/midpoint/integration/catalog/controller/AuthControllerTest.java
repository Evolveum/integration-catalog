/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.controller;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerDto;
import com.evolveum.midpoint.integration.catalog.dto.CurrentUserDto;
import com.evolveum.midpoint.integration.catalog.object.Vote;
import com.evolveum.midpoint.integration.catalog.security.CatalogOidcUserService;
import com.evolveum.midpoint.integration.catalog.configuration.TraceHeaders;
import com.evolveum.midpoint.integration.catalog.security.SecurityConfig;
import com.evolveum.midpoint.integration.catalog.service.ApplicationService;
import com.evolveum.midpoint.integration.catalog.service.AuthService;
import com.evolveum.midpoint.integration.catalog.service.MyItemsService;
import com.evolveum.midpoint.integration.catalog.service.TutorialStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests the security matrix of {@link SecurityConfig} together with the /api/auth endpoints — the
 * opposite setup to {@link ControllerTest}, which switches security off. Sessions are fabricated
 * with {@code oidcLogin()}, mirroring what {@link CatalogOidcUserService} grants after a real login.
 */
@WebMvcTest(controllers = {AuthController.class, Controller.class, IntegrationMethodController.class})
@Import({SecurityConfig.class, TraceHeaders.class}) // TraceHeaders: needed by RequestLoggingFilter
class AuthControllerTest {

    // JenkinsProperties needs no test setup: the application class's
    // @EnableConfigurationProperties registers it, and with no jenkins.* properties in the
    // test environment its callback token is null — the callback endpoints stay closed.

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    /** Needed by RequestValidationAdvice, which the slice picks up. */
    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.validation.ReferenceData referenceData;

    @MockitoBean
    private MyItemsService myItemsService;

    @MockitoBean
    private CatalogOidcUserService catalogOidcUserService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    // Collaborators of Controller, mocked so the slice loads; only a few are stubbed.
    @MockitoBean
    private ApplicationService applicationService;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.service.BundleService bundleService;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.mapper.ApplicationMapper applicationMapper;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.repository.ApplicationRepository applicationRepository;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.repository.RequestRepository requestRepository;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.repository.VoteRepository voteRepository;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.service.LogoStorageService logoStorageService;

    @MockitoBean
    private TutorialStorageService tutorialStorageService;

    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.repository.DownloadRepository downloadRepository;

    // Collaborator of IntegrationMethodController; the others above are shared with Controller.
    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.service.SupportTicketService supportTicketService;

    private static RequestPostProcessor readOnlyUser() {
        return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_ReadOnly"));
    }

    private static RequestPostProcessor contributor() {
        return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_OrganizationContributor"));
    }

    private static RequestPostProcessor superuser() {
        return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_Superuser"));
    }

    // ---- /api/auth ----

    @Test
    void meRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsOrganizationIdentity() throws Exception {
        when(authService.getCurrentUser(any(), any())).thenReturn(new CurrentUserDto(
                "olivia", "Olivia", "Parker", "olivia@acme.example",
                "OrganizationContributor", "acme", "Acme co."));

        mockMvc.perform(get("/api/auth/me").with(readOnlyUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("olivia"))
                .andExpect(jsonPath("$.role").value("OrganizationContributor"))
                .andExpect(jsonPath("$.organizationName").value("acme"))
                .andExpect(jsonPath("$.organizationDisplayName").value("Acme co."))
                .andExpect(jsonPath("$.firstName").value("Olivia"))
                .andExpect(jsonPath("$.lastName").value("Parker"));
    }

    @Test
    void allMaintainersIsSuperuserOnly() throws Exception {
        when(authService.getAllMaintainers()).thenReturn(List.of(
                new MaintainerDto(null, "olivia", null, MaintainerType.USER, "olivia"),
                new MaintainerDto(null, null, "acme", MaintainerType.ORG, "Acme co.")));

        mockMvc.perform(get("/api/auth/all-maintainers"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/all-maintainers").with(contributor()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auth/all-maintainers").with(superuser()))
                .andExpect(status().isOk());
    }

    // ---- catalog endpoint matrix ----

    @Test
    void catalogReadsArePublic() throws Exception {
        when(applicationService.list(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/applications"))
                .andExpect(status().isOk());
    }

    @Test
    void votingIsForAuthenticatedUsersIncludingReadOnly() throws Exception {
        Vote vote = new Vote();
        vote.setRequestId(1L);
        vote.setVoter("reader");
        when(applicationService.submitVote(eq(1L), any())).thenReturn(vote);

        mockMvc.perform(post("/api/requests/{id}/vote", 1L).with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/requests/{id}/vote", 1L).with(readOnlyUser()).with(csrf()))
                .andExpect(status().isCreated());
    }

    /**
     * Guards the matcher as much as the rule: it read {@code /vote/check} once, which matches no
     * request this application serves, so the endpoint was public while the matrix said otherwise.
     */
    @Test
    void checkingOwnVoteNeedsASession() throws Exception {
        when(applicationService.hasUserVoted(eq(1L), any())).thenReturn(true);

        mockMvc.perform(get("/api/requests/{id}/votes/check", 1L))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/requests/{id}/votes/check", 1L).with(readOnlyUser()))
                .andExpect(status().isOk());
    }

    @Test
    void uploadRequiresContributorRole() throws Exception {
        mockMvc.perform(post("/api/upload/connector").with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/upload/connector").with(readOnlyUser()).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void requestCreationAndCancellationRequireContributorRole() throws Exception {
        mockMvc.perform(post("/api/requests").with(readOnlyUser()).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/requests/{id}", 9L).with(readOnlyUser()).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void reviewWorkflowIsSuperuserOnly() throws Exception {
        mockMvc.perform(post("/api/integration-method/2/3/start-review")
                        .with(contributor()).with(csrf()))
                .andExpect(status().isForbidden());
    }

    // ---- integration method connectors ----

    private static final String METHOD_CONNECTORS =
            "/api/integration-method/{methodId}/{revision}/connectors";

    /** The detail page lists a method's connectors to anyone, like the rest of the page. */
    @Test
    void listingConnectorsOfAMethodIsPublic() throws Exception {
        when(applicationService.getConnectorsForIntegrationMethod(any(), eq("1.0"), any())).thenReturn(List.of());

        mockMvc.perform(get(METHOD_CONNECTORS, UUID.randomUUID(), "1.0"))
                .andExpect(status().isOk());
    }

    @Test
    void addingAConnectorNeedsAContributor() throws Exception {
        mockMvc.perform(post(METHOD_CONNECTORS, UUID.randomUUID(), "1.0")
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(METHOD_CONNECTORS, UUID.randomUUID(), "1.0")
                        .with(readOnlyUser()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }
}
