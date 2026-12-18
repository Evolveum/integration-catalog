/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.controller;

import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerDto;
import com.evolveum.midpoint.integration.catalog.dto.*;
import com.evolveum.midpoint.integration.catalog.exception.ObjectAlreadyExist;
import com.evolveum.midpoint.integration.catalog.form.ContinueForm;
import com.evolveum.midpoint.integration.catalog.form.FailForm;
import com.evolveum.midpoint.integration.catalog.form.SearchForm;
import com.evolveum.midpoint.integration.catalog.object.*;
import com.evolveum.midpoint.integration.catalog.configuration.TraceHeaders;
import com.evolveum.midpoint.integration.catalog.security.SecurityConfig;
import com.evolveum.midpoint.integration.catalog.service.ApplicationService;
import com.evolveum.midpoint.integration.catalog.service.TutorialStorageService;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;
import com.evolveum.midpoint.integration.catalog.validation.RequestValidationException;
import com.evolveum.midpoint.integration.catalog.validation.ResponseValidationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Disabled;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for the REST Controller, over MockMvc and a mocked ApplicationService.
 *
 * Security is deliberately switched off so these exercise the MVC layer only; the caller identity
 * is passed as a request principal instead. Excluding SecurityConfig leaves neither an HttpSecurity
 * bean nor the application's lazy client registration repository, so both halves of the OAuth2
 * client auto-configuration have to go with it - the registration half would otherwise try to
 * reach the identity provider while the context starts, which no test here needs running.
 */
@WebMvcTest(controllers = Controller.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = SecurityConfig.class),
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class })
@AutoConfigureMockMvc(addFilters = false)
@Import(TraceHeaders.class) // needed by RequestLoggingFilter, which the slice picks up
class ControllerTest {

    private static final Authentication VOTER_AUTH =
            new UsernamePasswordAuthenticationToken("voter@example.com", "n/a");

    /** A publish of a new application, method and connector that passes every check. */
    private static final String VALID_UPLOAD = """
            {
              "application": {"displayName": "Acme HR", "origins": [], "tags": []},
              "integrationMethod": {"displayName": "Acme HR via LDAP", "maintainer": {"category": "COMMUNITY"},
                                    "typeIds": [1], "midpointMinVersion": 1},
              "connector": {"displayName": "LDAP", "framework": "JAVA_BASED", "version": "1.0.0",
                            "license": "APACHE_2", "buildFramework": "MAVEN", "maintainer": {"category": "COMMUNITY"},
                            "gitCloneUrl": "https://github.com/example/ldap.git", "commitTag": "v1.0.0",
                            "connectorMinVersion": "1.0.0"},
              "integrationMethodCapabilities": [],
              "connectorCapabilities": []
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ApplicationService applicationService;

    /** What request bodies are validated against (RequestValidationAdvice); every lookup misses unless stubbed. */
    @MockitoBean
    private com.evolveum.midpoint.integration.catalog.validation.ReferenceData referenceData;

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

    private UUID testAppId;
    private UUID testVersionId;
    private Application testApplication;
    private Request testRequest;
    private Vote testVote;

    @BeforeEach
    void setUp() {
        testAppId = UUID.randomUUID();
        testVersionId = UUID.randomUUID();

        // Setup test Application
        testApplication = new Application();
        testApplication.setId(testAppId);
        testApplication.setName("test_app");
        testApplication.setDisplayName("Test Application");
        testApplication.setDescription("Test Description");
        testApplication.setLifecycleState(Application.ApplicationLifecycleType.ACTIVE);
        testApplication.setCreatedAt(LocalDateTime.now());
        testApplication.setUpdated(LocalDateTime.now());

        // Setup test Request
        testRequest = new Request();
        testRequest.setId(1L);
        testRequest.setApplication(testApplication);
        testRequest.setRequester("test@example.com");

        // Setup test Vote
        testVote = new Vote();
        testVote.setRequestId(1L);
        testVote.setVoter("voter@example.com");
    }

    // ===== GET /api/applications/{id} =====

    @Test
    void getApplicationShouldReturnApplicationWhenExists() throws Exception {
        ApplicationDto dto = ApplicationDto.builder()
                .id(testAppId)
                .displayName("Test Application")
                .description("Test Description")
                .lifecycleState("ACTIVE")
                .createdAt(LocalDateTime.now())
                .updated(LocalDateTime.now())
                .build();

        when(applicationService.getApplication(testAppId)).thenReturn(testApplication);
        when(applicationMapper.mapToApplicationDto(testApplication, null)).thenReturn(dto);

        mockMvc.perform(get("/api/applications/{id}", testAppId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(testAppId.toString()))
                .andExpect(jsonPath("$.displayName").value("Test Application"));

        verify(applicationService).getApplication(testAppId);
        verify(applicationMapper).mapToApplicationDto(testApplication, null);
    }

    @Test
    void getApplicationShouldReturnNotFoundWhenNotExists() throws Exception {
        UUID nonExistentId = UUID.randomUUID();
        when(applicationService.getApplication(nonExistentId))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found with id: " + nonExistentId));

        mockMvc.perform(get("/api/applications/{id}", nonExistentId))
                .andExpect(status().isNotFound());

        verify(applicationService).getApplication(nonExistentId);
    }

    // ===== GET /api/connid-versions/{id} — endpoint removed after DB rework =====

    @Disabled("Endpoint /api/connid-versions/{id} was removed in the DB rework")
    @Test
    void getConnectorVersionShouldReturnVersionWhenExists() throws Exception {
    }

    @Disabled("Endpoint /api/connid-versions/{id} was removed in the DB rework")
    @Test
    void getConnectorVersionShouldReturnNotFoundWhenNotExists() throws Exception {
    }

    // ===== GET /api/application-tags =====

    @Test
    void getApplicationTagsShouldReturnAllTags() throws Exception {
        ApplicationTagDto tag1 = new ApplicationTagDto(1L, "category_ldap", "LDAP", "CATEGORY");
        ApplicationTagDto tag2 = new ApplicationTagDto(2L, "category_hr", "HR Systems", "CATEGORY");

        List<ApplicationTagDto> tags = Arrays.asList(tag1, tag2);
        when(applicationService.getApplicationTags()).thenReturn(tags);

        mockMvc.perform(get("/api/application-tags"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("category_ldap"))
                .andExpect(jsonPath("$[1].displayName").value("HR Systems"));

        verify(applicationService).getApplicationTags();
    }

    // ===== GET /api/countries-of-origin =====

    @Test
    void getCountriesOfOriginShouldReturnAllCountries() throws Exception {
        CountryOfOrigin country1 = new CountryOfOrigin();
        country1.setId(1L);
        country1.setName("US");
        country1.setDisplayName("United States");

        CountryOfOrigin country2 = new CountryOfOrigin();
        country2.setId(2L);
        country2.setName("CZ");
        country2.setDisplayName("Czech Republic");

        List<CountryOfOrigin> countries = Arrays.asList(country1, country2);
        when(applicationService.getCountriesOfOrigin()).thenReturn(countries);

        mockMvc.perform(get("/api/countries-of-origin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("US"))
                .andExpect(jsonPath("$[1].displayName").value("Czech Republic"));

        verify(applicationService).getCountriesOfOrigin();
    }

    // ===== POST /api/upload/continue/{oid} =====

    @Test
    void completeBuildSuccessfullyShouldReturnOkWhenSuccessful() throws Exception {
        ContinueForm continueForm = new ContinueForm();
        continueForm.setConnectorBundle("test-bundle");
        continueForm.setConnectorVersion("1.0.0");
        continueForm.setDownloadLink("http://example.com/download");
        continueForm.setPublishTime(System.currentTimeMillis());
        continueForm.setConnectorClass("com.evolveum.polygon.connector.test.TestConnector");
        continueForm.setCapability(
                List.of(CapabilityType.SCHEMA,
                        CapabilityType.TEST,
                        CapabilityType.VALIDATE,
                        CapabilityType.READ,
                        CapabilityType.SEARCH
                ));
        continueForm.setIntegrationMethodRevision("1.0");
        continueForm.setConnectorBundleVersionId("12");
        continueForm.setConnectorBundleVersionRevision("1");

        doNothing().when(applicationService).successBuild(eq(testVersionId), any(ContinueForm.class));

        mockMvc.perform(post("/api/upload/continue/{oid}", testVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(continueForm)))
                .andExpect(status().isOk());

        verify(applicationService).successBuild(eq(testVersionId), any(ContinueForm.class));
    }

    // ===== POST /api/upload/continue/fail/{oid} =====

    @Test
    void completeBuildWithFailureShouldReturnOkWhenSuccessful() throws Exception {
        FailForm failForm = new FailForm();
        failForm.setErrorMessage("Build failed due to compilation error");
        failForm.setIntegrationMethodRevision("1.0");
        failForm.setConnectorBundleVersionId("12");
        failForm.setConnectorBundleVersionRevision("1");

        doNothing().when(applicationService).failBuild(eq(testVersionId), any(FailForm.class));

        mockMvc.perform(post("/api/upload/continue/fail/{oid}", testVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(failForm)))
                .andExpect(status().isOk());

        verify(applicationService).failBuild(eq(testVersionId), any(FailForm.class));
    }

    /** The pipeline must say which build it reports on; nothing is stored otherwise. */
    @Test
    void completeBuildWithFailureShouldReturnBadRequestWithoutTheBuild() throws Exception {
        FailForm failForm = new FailForm();
        failForm.setErrorMessage("Build failed due to compilation error");
        failForm.setIntegrationMethodRevision("1.0");

        mockMvc.perform(post("/api/upload/continue/fail/{oid}", testVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(failForm)))
                .andExpect(status().isBadRequest())
                .andExpect(rejected("connectorBundleVersionId"));

        verify(applicationService, never()).failBuild(any(), any());
    }

    // ===== POST /api/applications/search/{size}/{page} =====

    @Test
    void searchApplicationShouldReturnPagedResults() throws Exception {
        SearchForm searchForm = new SearchForm();
        searchForm.setKeyword("test");

        ApplicationCardDto card = new ApplicationCardDto(testAppId, "Test", null, null, "ACTIVE",
                null, null, null, null, null, null, null, null, null, null, null);
        Page<ApplicationCardDto> page = new PageImpl<>(Collections.singletonList(card));
        when(applicationService.searchApplication(any(SearchForm.class), eq(0), eq(10)))
                .thenReturn(page);

        mockMvc.perform(post("/api/applications/search/{size}/{page}", 10, 0)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(searchForm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(testAppId.toString()));

        verify(applicationService).searchApplication(any(SearchForm.class), eq(0), eq(10));
    }

    @Test
    void searchApplicationShouldReturnBadRequestForAPageSizeOutOfRange() throws Exception {
        mockMvc.perform(post("/api/applications/search/{size}/{page}", 0, -1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(rejected("size", "page"));

        verify(applicationService, never()).searchApplication(any(), anyInt(), anyInt());
    }

    // ===== GET /api/requests/{id} =====

    @Test
    void getRequestShouldReturnRequestWhenExists() throws Exception {
        when(applicationService.getRequest(1L)).thenReturn(Optional.of(testRequest));

        mockMvc.perform(get("/api/requests/{id}", 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.requester").value("test@example.com"))
                .andExpect(jsonPath("$.applicationId").value(testAppId.toString()))
                .andExpect(jsonPath("$.application").doesNotExist())
                .andExpect(jsonPath("$.votes").isArray());

        verify(applicationService).getRequest(1L);
    }

    // ===== response validation =====

    /** The catalog's own data breaking a rule is a server fault: a 500, and the body is not sent. */
    @Test
    void invalidResponseIsNotSent() throws Exception {
        when(applicationService.getMidpointVersions())
                .thenReturn(List.of(new MidpointVersionDto(1, "4.8", null, true),
                        new MidpointVersionDto(null, null, null, false)));

        MvcResult result = mockMvc.perform(get("/api/midpoint-versions"))
                .andExpect(status().isInternalServerError())
                .andReturn();

        assertThat(result.getResolvedException()).isInstanceOfSatisfying(ResponseValidationException.class,
                e -> assertThat(e.getErrors()).extracting(InvalidField::field).containsExactly("[1].id", "[1].version"));
        assertThat(result.getResponse().getContentAsString()).doesNotContain("4.8");
    }

    @Test
    void getRequestShouldReturnNotFoundWhenNotExists() throws Exception {
        when(applicationService.getRequest(999L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/requests/{id}", 999L))
                .andExpect(status().isNotFound());

        verify(applicationService).getRequest(999L);
    }

    // ===== GET /api/applications/{appId}/request =====

    @Test
    void getRequestForApplicationShouldReturnRequest() throws Exception {
        when(applicationService.getRequestForApplication(testAppId)).thenReturn(Optional.of(testRequest));

        mockMvc.perform(get("/api/applications/{appId}/request", testAppId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.requester").value("test@example.com"));

        verify(applicationService).getRequestForApplication(testAppId);
    }

    @Test
    void getRequestForApplicationShouldReturnNotFoundWhenNotExists() throws Exception {
        when(applicationService.getRequestForApplication(testAppId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/applications/{appId}/request", testAppId))
                .andExpect(status().isNotFound());

        verify(applicationService).getRequestForApplication(testAppId);
    }

    // ===== POST /api/request =====

    @Test
    void createRequestShouldReturnCreatedWhenValid() throws Exception {
        RequestFormDto dto = new RequestFormDto(
                "Slack",
                "cloud-based",
                "Slack integration for team communication",
                "Provision users and channels from midPoint",
                1,
                "1.0",
                "test@example.com",
                false,
                List.of(new IntegrationMethodObjectCapabilitiesDto("Account", List.of(
                        new IntegrationMethodCapabilityStateDto("READ", CapabilityState.YES),
                        new IntegrationMethodCapabilityStateDto("SEARCH", CapabilityState.YES),
                        new IntegrationMethodCapabilityStateDto("DELETE", CapabilityState.NO))))
        );

        when(referenceData.integrationMethodTypeExists(1)).thenReturn(true);
        when(referenceData.capabilityOfferedForMethod(anyString())).thenReturn(true);
        when(applicationService.createRequestFromForm(any(RequestFormDto.class), anyString()))
                .thenReturn(testRequest);

        mockMvc.perform(post("/api/requests")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));

        verify(applicationService).createRequestFromForm(any(RequestFormDto.class), anyString());
    }

    @Test
    void createRequestShouldReturnBadRequestWhenInvalid() throws Exception {
        RequestFormDto dto = new RequestFormDto(
                "", // Empty name - invalid
                null,
                "", // Empty description - invalid
                "", // Empty integration need - invalid
                null,
                null,
                null,
                null,
                null
        );

        mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest())
                .andExpect(rejected("integrationApplicationName", "description", "integrationNeed",
                        "integrationMethodTypeId", "openToCollaborate"));

        verify(applicationService, never()).createRequestFromForm(any(RequestFormDto.class), anyString());
    }

    /** A field the request type does not have, such as the removed requester, is refused, not ignored. */
    @Test
    void createRequestShouldReturnBadRequestForAnUnknownField() throws Exception {
        mockMvc.perform(post("/api/requests")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"integrationApplicationName\": \"Slack\", \"requester\": \"someone@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException())
                        .isInstanceOf(HttpMessageNotReadableException.class)
                        .cause().isInstanceOf(UnrecognizedPropertyException.class));

        verify(applicationService, never()).createRequestFromForm(any(RequestFormDto.class), anyString());
    }

    // ===== POST /api/requests/{requestId}/vote =====

    @Test
    void submitVoteShouldReturnCreatedWhenSuccessful() throws Exception {
        when(applicationService.submitVote(1L, "voter@example.com")).thenReturn(testVote);

        mockMvc.perform(post("/api/requests/{requestId}/vote", 1L)
                        .principal(VOTER_AUTH))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestId").value(1))
                .andExpect(jsonPath("$.voter").value("voter@example.com"));

        verify(applicationService).submitVote(1L, "voter@example.com");
    }

    @Test
    void submitVoteShouldReturnBadRequestWhenAlreadyVoted() throws Exception {
        when(applicationService.submitVote(1L, "voter@example.com"))
                .thenThrow(new IllegalArgumentException("User has already voted"));

        mockMvc.perform(post("/api/requests/{requestId}/vote", 1L)
                        .principal(VOTER_AUTH))
                .andExpect(status().isBadRequest());

        verify(applicationService).submitVote(1L, "voter@example.com");
    }

    // ===== GET /api/requests/{requestId}/votes/count =====

    @Test
    void getVoteCountShouldReturnCount() throws Exception {
        when(applicationService.getVoteCount(1L)).thenReturn(5L);

        mockMvc.perform(get("/api/requests/{requestId}/votes/count", 1L))
                .andExpect(status().isOk())
                .andExpect(content().string("5"));

        verify(applicationService).getVoteCount(1L);
    }

    // ===== GET /api/requests/{requestId}/votes/check =====

    @Test
    void hasUserVotedShouldReturnTrueWhenVoted() throws Exception {
        when(applicationService.hasUserVoted(1L, "voter@example.com")).thenReturn(true);

        mockMvc.perform(get("/api/requests/{requestId}/votes/check", 1L)
                        .principal(VOTER_AUTH))
                .andExpect(status().isOk())
                .andExpect(content().string("true"));

        verify(applicationService).hasUserVoted(1L, "voter@example.com");
    }

    @Test
    void hasUserVotedShouldReturnFalseWhenNotVoted() throws Exception {
        when(applicationService.hasUserVoted(1L, "voter@example.com")).thenReturn(false);

        mockMvc.perform(get("/api/requests/{requestId}/votes/check", 1L)
                        .principal(VOTER_AUTH))
                .andExpect(status().isOk())
                .andExpect(content().string("false"));

        verify(applicationService).hasUserVoted(1L, "voter@example.com");
    }

    // ===== GET /api/categories/counts =====

    @Test
    void getCategoryCountsShouldReturnCounts() throws Exception {
        List<CategoryCountDto> counts = Arrays.asList(
                new CategoryCountDto("LDAP", 5L),
                new CategoryCountDto("HR Systems", 3L)
        );
        when(applicationService.getCategoryCounts()).thenReturn(counts);

        mockMvc.perform(get("/api/categories/counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].displayName").value("LDAP"))
                .andExpect(jsonPath("$[0].count").value(5));

        verify(applicationService).getCategoryCounts();
    }

    // ===== GET /api/applications =====

    @Test
    void getAllApplicationsShouldReturnList() throws Exception {
        ApplicationCardDto dto = new ApplicationCardDto(
                testAppId,
                "Test Application",
                "Test Description",
                null,
                "ACTIVE",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        List<ApplicationCardDto> applications = Collections.singletonList(dto);
        Page<ApplicationCardDto> page = new PageImpl<>(applications);
        when(applicationService.list(any(), eq(null), eq(null))).thenReturn(page);

        mockMvc.perform(get("/api/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(testAppId.toString()))
                .andExpect(jsonPath("$[0].displayName").value("Test Application"));

        verify(applicationService).list(any(), eq(null), eq(null));
    }

    @Test
    void getAllApplicationsShouldReturnEmptyListWhenNoApplications() throws Exception {
        Page<ApplicationCardDto> emptyPage = new PageImpl<>(Collections.emptyList());
        when(applicationService.list(any(), eq(null), eq(null))).thenReturn(emptyPage);

        mockMvc.perform(get("/api/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(applicationService).list(any(), eq(null), eq(null));
    }

    /**
     * The happy path: nothing else claims the class the build reports, so the service returns
     * without complaint and the request is answered 200.
     */
    @Test
    void verifyAcceptsAClassNoOtherConnectorClaims() throws Exception {
        VerifyBundleInformationForm form = verifyForm();

        mockMvc.perform(post("/api/upload/verify/{oid}", testVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)))
                .andExpect(status().isOk());

        ArgumentCaptor<VerifyBundleInformationForm> sent =
                ArgumentCaptor.forClass(VerifyBundleInformationForm.class);
        verify(applicationService).verify(eq(testVersionId), sent.capture());
        assertEquals("com.evolveum.polygon.connector.test.TestFooConnector", sent.getValue().getClassName());
        assertEquals("1.0.0", sent.getValue().getVersion());
        assertEquals("test-bundle", sent.getValue().getBundleName());
    }

    /**
     * The bundle version already holds that connector class, which the service reports by
     * throwing. The controller answers 409 rather than letting a second connector claim it.
     */
    @Test
    void verifyReportsAConflictWhenTheClassIsAlreadyInTheBundleVersion() throws Exception {
        doThrow(new ObjectAlreadyExist("Bundle test-bundle version 1.0.0 already contains connector"
                + " class com.evolveum.polygon.connector.test.TestFooConnector"))
                .when(applicationService).verify(eq(testVersionId), any(VerifyBundleInformationForm.class));

        mockMvc.perform(post("/api/upload/verify/{oid}", testVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(verifyForm())))
                .andExpect(status().isConflict());

        verify(applicationService).verify(eq(testVersionId), any(VerifyBundleInformationForm.class));
    }

    /** What a build reports back about the bundle it has just produced. */
    private static VerifyBundleInformationForm verifyForm() {
        VerifyBundleInformationForm form = new VerifyBundleInformationForm();
        form.setClassName("com.evolveum.polygon.connector.test.TestFooConnector");
        form.setVersion("1.0.0");
        form.setBundleName("test-bundle");
        form.setIntegrationMethodRevision("1.0");
        form.setConnectorBundleVersionId("12");
        form.setConnectorBundleVersionRevision("1");
        return form;
    }

    // ===== GET /api/connectors/catalog =====

    @Test
    void getCatalogConnectorsShouldReturnList() throws Exception {
        CatalogConnectorDto dto = new CatalogConnectorDto(
                1,
                7,
                "LDAP Connector",
                "LDAP connector for directory services",
                "1.0.0",
                "Polygon LDAP",
                new MaintainerDto(2L, null, null, MaintainerType.EVOLVEUM, "Evolveum"),
                "Evolveum",
                "APACHE_2",
                "MAVEN",
                "JAVA_BASED",
                "https://github.com/Evolveum/connector-ldap",
                "https://github.com/Evolveum/connector-ldap/tree/v1.0.0",
                "https://github.com/Evolveum/connector-ldap.git",
                null,
                "v1.0.0",
                null,
                "com.evolveum.polygon.connector.ldap.LdapConnector",
                List.of(),
                List.of(new ConnectorTagDto("obsolete", "Obsolete"))
        );
        when(applicationService.listCatalogConnectors()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/connectors/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].displayName").value("LDAP Connector"))
                .andExpect(jsonPath("$[0].bundleFramework").value("JAVA_BASED"))
                .andExpect(jsonPath("$[0].tags[0].name").value("obsolete"));

        verify(applicationService).listCatalogConnectors();
    }

    @Test
    void getCatalogConnectorsShouldReturnEmptyListWhenNoneActive() throws Exception {
        when(applicationService.listCatalogConnectors()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/connectors/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(applicationService).listCatalogConnectors();
    }

    // ===== POST /api/upload/integration =====

    @Test
    void uploadConnectorShouldReturnOkWhenSuccessful() throws Exception {
        when(applicationService.uploadIntegration(any(UploadIntegrationDto.class), anyString()))
                .thenReturn("app-uuid|method-uuid");

        acceptReferenceData();
        mockMvc.perform(post("/api/upload/integration")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_UPLOAD))
                .andExpect(status().isOk());

        verify(applicationService).uploadIntegration(any(UploadIntegrationDto.class), anyString());
    }

    @Test
    void uploadConnectorShouldReturnBadRequestOnIllegalArgument() throws Exception {
        when(applicationService.uploadIntegration(any(UploadIntegrationDto.class), anyString()))
                .thenThrow(new IllegalArgumentException("Framework must be specified"));

        acceptReferenceData();
        mockMvc.perform(post("/api/upload/integration")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_UPLOAD))
                .andExpect(status().isBadRequest());

        verify(applicationService).uploadIntegration(any(UploadIntegrationDto.class), anyString());
    }

    @Test
    void uploadConnectorShouldReturnConflictOnDuplicateBundle() throws Exception {
        when(applicationService.uploadIntegration(any(UploadIntegrationDto.class), anyString()))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        acceptReferenceData();
        mockMvc.perform(post("/api/upload/integration")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_UPLOAD))
                .andExpect(status().isConflict());

        verify(applicationService).uploadIntegration(any(UploadIntegrationDto.class), anyString());
    }

    @Test
    void uploadConnectorShouldReturnBadRequestForAnEmptyPublish() throws Exception {
        mockMvc.perform(post("/api/upload/integration")
                        .principal(VOTER_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(rejected("application", "integrationMethod", "connector"));

        verify(applicationService, never()).uploadIntegration(any(), anyString());
    }

    /** midPoint version, method type and capabilities exist; the rest of the lookups miss. */
    private void acceptReferenceData() {
        when(referenceData.midpointVersionOrder(anyInt())).thenReturn(java.util.OptionalInt.of(0));
        when(referenceData.integrationMethodTypeExists(anyInt())).thenReturn(true);
        when(referenceData.capabilityExists(anyString())).thenReturn(true);
        when(referenceData.capabilityOfferedForMethod(anyString())).thenReturn(true);
    }

    /** A 400 whose rejected fields are exactly these, in order. */
    private static ResultMatcher rejected(String... fields) {
        return result -> assertThat(result.getResolvedException())
                .isInstanceOfSatisfying(RequestValidationException.class, e -> assertThat(e.getErrors())
                        .extracting(InvalidField::field).containsExactly(fields));
    }

    // ===== GET /api/connectors/active =====

//    @Test
//    void getActiveConnectorsShouldReturnList() throws Exception {
//        ActiveConnectorDto dto = new ActiveConnectorDto(
//                testAppId,
//                "Test Application",
//                "Test Description",
//                null,
//                null,
//                null,
//                null,
//                null,
//                null
//        );
//
//        List<ActiveConnectorDto> connectors = Collections.singletonList(dto);
//        when(applicationService.listActiveConnectors()).thenReturn(connectors);
//
//        mockMvc.perform(get("/api/connectors/active"))
//                .andExpect(status().isOk())
//                .andExpect(jsonPath("$.length()").value(1))
//                .andExpect(jsonPath("$[0].id").value(testAppId.toString()))
//                .andExpect(jsonPath("$[0].displayName").value("Test Application"));
//
//        verify(applicationService).listActiveConnectors();
//    }
//
//    @Test
//    void getActiveConnectorsShouldReturnEmptyListWhenNoActiveConnectors() throws Exception {
//        when(applicationService.listActiveConnectors()).thenReturn(Collections.emptyList());
//
//        mockMvc.perform(get("/api/connectors/active"))
//                .andExpect(status().isOk())
//                .andExpect(jsonPath("$.length()").value(0));
//
//        verify(applicationService).listActiveConnectors();
//    }
}
