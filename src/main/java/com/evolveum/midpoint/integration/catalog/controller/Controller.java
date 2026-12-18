/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.controller;

import com.evolveum.midpoint.integration.catalog.dto.*;
import com.evolveum.midpoint.integration.catalog.exception.ObjectAlreadyExist;
import com.evolveum.midpoint.integration.catalog.form.ContinueForm;
import com.evolveum.midpoint.integration.catalog.form.FailForm;
import com.evolveum.midpoint.integration.catalog.form.SearchForm;
import com.evolveum.midpoint.integration.catalog.object.*;
import com.evolveum.midpoint.integration.catalog.repository.RequestRepository;
import com.evolveum.midpoint.integration.catalog.service.ApplicationService;
import com.evolveum.midpoint.integration.catalog.service.LogoStorageService;
import com.evolveum.midpoint.integration.catalog.service.TutorialStorageService;
import com.evolveum.midpoint.integration.catalog.mapper.ApplicationMapper;
import com.evolveum.midpoint.integration.catalog.validation.RequestParameters;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api")
@Tag(name = "Integration catalog", description = "API for managing endpoints of Integration catalog")
public class Controller {

    private final ApplicationService applicationService;
    private final LogoStorageService logoStorageService;
    private final TutorialStorageService tutorialStorageService;
    private final RequestRepository requestRepository;
    private final ApplicationMapper applicationMapper;

    public Controller(ApplicationService applicationService,
                      LogoStorageService logoStorageService,
                      TutorialStorageService tutorialStorageService,
                      RequestRepository requestRepository,
                      ApplicationMapper applicationMapper) {
        this.applicationService = applicationService;
        this.logoStorageService = logoStorageService;
        this.tutorialStorageService = tutorialStorageService;
        this.requestRepository = requestRepository;
        this.applicationMapper = applicationMapper;
    }

    @Operation(summary = "Get application by ID",
            description = "Fetches a single application by its UUID. An authenticated caller also "
                    + "receives the support ticket of every revision they are the submitting side "
                    + "or the reviewer of; for anyone else the ticket fields are left empty.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Application found"),
            @ApiResponse(responseCode = "404", description = "Application not found")
    })
    @GetMapping("/applications/{id}")
    public ResponseEntity<ApplicationDto> getApplication(@PathVariable UUID id,
                                                        Authentication authentication) {
        try {
            Application app = applicationService.getApplication(id);
            // Null for an anonymous read, which is allowed here - it only means no ticket fields.
            String viewer = authentication != null ? authentication.getName() : null;
            ApplicationDto dto = applicationMapper.mapToApplicationDto(app, viewer);
            return ResponseEntity.ok(dto);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("getApplication failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                "Failed to load application: " + ex.getMessage(), ex);
        }
    }

    @Operation(summary = "Get all application tags",
            description = "Fetches all application tags")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Application tags found"),
            @ApiResponse(responseCode = "404", description = "Application tags not found")
    })
    @GetMapping("/application-tags")
    public ResponseEntity<List<ApplicationTagDto>> getApplicationTags() {
        try {
            return ResponseEntity.ok(applicationService.getApplicationTags());
        } catch (RuntimeException ex) {
            log.error("getApplicationTags failed: {}", ex.getMessage(), ex);
            return ResponseEntity.notFound().build();
        }
    }

    @Operation(summary = "Get all integration method types",
            description = "Fetches all available integration method types")
    @ApiResponse(responseCode = "200", description = "Integration method types retrieved successfully")
    @GetMapping("/integration-method-types")
    public ResponseEntity<List<IntegrationMethodTypeDto>> getIntegrationMethodTypes() {
        return ResponseEntity.ok(applicationService.getIntegrationMethodTypes().stream()
                .map(IntegrationMethodTypeDto::from)
                .toList());
    }

    @Operation(summary = "Get all MidPoint versions",
            description = "Fetches all available MidPoint versions")
    @ApiResponse(responseCode = "200", description = "MidPoint versions retrieved successfully")
    @GetMapping("/midpoint-versions")
    public ResponseEntity<List<MidpointVersionDto>> getMidpointVersions() {
        return ResponseEntity.ok(applicationService.getMidpointVersions());
    }

    @Operation(summary = "Get all countries of origin",
            description = "Fetches all countries of origin")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Countries of origin found"),
            @ApiResponse(responseCode = "404", description = "Countries of origin not found")
    })
    @GetMapping("/countries-of-origin")
    public ResponseEntity<List<CountryOfOriginDto>> getCountriesOfOrigin() {
        try {
            return ResponseEntity.ok(applicationService.getCountriesOfOrigin().stream()
                    .map(c -> new CountryOfOriginDto(c.getId(), c.getName(), c.getDisplayName()))
                    .toList());
        } catch (RuntimeException ex) {
            log.error("getCountriesOfOrigin failed: {}", ex.getMessage(), ex);
            return ResponseEntity.notFound().build();
        }
    }

    @Operation(summary = "Check if a connector version already exists",
            description = "Returns true when another connector with the same bundle name and class name "
                    + "already carries the given version. Informational only — duplicates are not blocked; "
                    + "the reviewer decides whether the existing version should be reused.")
    @GetMapping("/upload/check-version")
    public ResponseEntity<Boolean> checkConnectorVersionExists(
            @RequestParam String bundleName,
            @RequestParam(required = false) String className,
            @RequestParam String version,
            @RequestParam(required = false) Integer excludeConnectorId) {
        RequestParameters.connectorVersionCheck(bundleName, className, version, excludeConnectorId);
        return ResponseEntity.ok(applicationService.checkConnectorVersionExists(
                bundleName, className, version, excludeConnectorId));
    }

    @Operation(summary = "Upload integration")
    @PostMapping("/upload/integration")
    public ResponseEntity<String> uploadConnector(
            @RequestBody UploadIntegrationDto dto,
            Authentication authentication) {
        try {
            return ResponseEntity.status(HttpStatus.OK).body(applicationService.uploadIntegration(dto, authentication.getName()));
        } catch (IllegalArgumentException e) {
            log.warn("uploadConnector rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            log.warn("uploadConnector rejected: {}", e.getMostSpecificCause().getMessage());
            // The cause names the constraint and the values; it stays in the log above.
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Publish failed due to a data conflict (e.g. duplicate bundle version).");
        }
    }

    @Operation(summary = "Upload status - success")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Upload status - success worked"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Upload status - success did not work")
    })
    @PostMapping("/upload/continue/{oid}")
    public ResponseEntity<Void> completeBuildSuccessfully(@RequestBody ContinueForm continueForm, @PathVariable UUID oid) {
        applicationService.successBuild(oid, continueForm);
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "Upload status - fail")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Upload status - failed"),
            @ApiResponse(responseCode = "404", description = "Upload status - did not fail")
    })
    @PostMapping("/upload/continue/fail/{oid}")
    public ResponseEntity<Void> completeBuildWithFailure(@RequestBody FailForm failForm, @PathVariable UUID oid) {
        applicationService.failBuild(oid, failForm);
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "Search applications by parameters")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Matching applications, an empty page when none match")
    })
    @PostMapping("/applications/search/{size}/{page}")
    public ResponseEntity<Page<ApplicationCardDto>> searchApplication(
            @RequestBody SearchForm searchForm,
            @PathVariable int size,
            @PathVariable int page) {
        RequestParameters.searchPage(size, page);
        return ResponseEntity.ok(applicationService.searchApplication(searchForm, page, size));
    }

    @Operation(summary = "Search integration methods by parameters",
            description = "Returns the matching methods the caller may see: every ACTIVE one, and the ones "
                    + "not approved yet only to whoever may edit them")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Matching integration methods, an empty page when none match")
    })
    @PostMapping("/integration-methods/search/{size}/{page}")
    public ResponseEntity<Page<IntegrationMethodDto>> searchIntegrationMethods(
            @RequestBody SearchForm searchForm,
            @PathVariable int size,
            @PathVariable int page,
            Authentication authentication) {
        RequestParameters.searchPage(size, page);
        String viewer = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(applicationService.searchIntegrationMethods(searchForm, page, size, viewer));
    }

    @Operation(summary = "Get Request by ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Request found"),
            @ApiResponse(responseCode = "404", description = "Request not found")
    })
    @GetMapping("/requests/{id}")
    public ResponseEntity<RequestDto> getRequest(@PathVariable Long id) {
        return applicationService.getRequest(id)
                .map(request -> ResponseEntity.ok(RequestDto.from(request)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
    }

    @Operation(summary = "Get Request for Application ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Request found"),
            @ApiResponse(responseCode = "404", description = "Request not found")
    })
    @GetMapping("/applications/{appId}/request")
    public ResponseEntity<RequestDto> getRequestForApplication(@PathVariable UUID appId) {
        return applicationService.getRequestForApplication(appId)
                .map(request -> ResponseEntity.ok(RequestDto.from(request)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found for application"));
    }

    @Operation(summary = "Create Request from Form",
            description = "Creates a new Application with lifecycle state REQUESTED and associated Request from the request form submission")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Request created successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid request data")
    })
    @PostMapping("/requests")
    public ResponseEntity<RequestDto> createRequest(@RequestBody RequestFormDto dto,
                                                    Authentication authentication) {
        try {
            Request created = applicationService.createRequestFromForm(dto, authentication.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(RequestDto.from(created));
        } catch (IllegalArgumentException ex) {
            log.warn("createRequest rejected: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (Exception ex) {
            log.error("createRequest failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to create request: " + ex.getMessage());
        }
    }

    @Operation(summary = "Cancel request",
            description = "Cancels a request and deletes its associated application")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Request cancelled successfully"),
            @ApiResponse(responseCode = "404", description = "Request not found")
    })
    @DeleteMapping("/requests/{requestId}")
    public ResponseEntity<Void> cancelRequest(@PathVariable Long requestId, Authentication authentication) {
        try {
            applicationService.cancelRequest(requestId, authentication.getName());
            return ResponseEntity.noContent().build();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            log.warn("cancelRequest rejected: {}", ex.getMessage());
            throw ClientErrors.notFound(ex);
        } catch (Exception ex) {
            log.error("cancelRequest failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to cancel request: " + ex.getMessage());
        }
    }

    @Operation(summary = "Submit vote for request",
            description = "Allows a logged-in user to vote for a request. Each user can only vote once per request.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Vote submitted successfully"),
            @ApiResponse(responseCode = "400", description = "User already voted or request not found")
    })
    @PostMapping("/requests/{requestId}/vote")
    public ResponseEntity<VoteDto> submitVote(@PathVariable Long requestId, Authentication authentication) {
        try {
            Vote vote = applicationService.submitVote(requestId, authentication.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(VoteDto.from(vote));
        } catch (IllegalArgumentException ex) {
            log.warn("submitVote rejected: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @Operation(summary = "Get vote count for request",
            description = "Returns the total number of votes for a specific request")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Vote count retrieved successfully")
    })
    @GetMapping("/requests/{requestId}/votes/count")
    public ResponseEntity<Long> getVoteCount(@PathVariable Long requestId) {
        long count = applicationService.getVoteCount(requestId);
        return ResponseEntity.ok(count);
    }

    @Operation(summary = "Check if the caller has voted",
            description = "Whether the session's own user has already voted for a request. The answer"
                    + " says nothing without a session, so the endpoint requires one.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Check completed successfully"),
            @ApiResponse(responseCode = "401", description = "No session to answer about")
    })
    @GetMapping("/requests/{requestId}/votes/check")
    public ResponseEntity<Boolean> hasUserVoted(@PathVariable Long requestId, Authentication authentication) {
        return ResponseEntity.ok(applicationService.hasUserVoted(requestId, authentication.getName()));
    }

    @Operation(summary = "Show counts of categories")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Category counts retrieved successfully"),
            @ApiResponse(responseCode = "404", description = "Failed to retrieve category counts")
    })
    @GetMapping("/categories/counts")
    public ResponseEntity<List<CategoryCountDto>> getCategoryCounts() {
        return ResponseEntity.ok(applicationService.getCategoryCounts());
    }

    @Operation(summary = "Show all available applications",
            description = "Returns a list of application cards for display")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Applications retrieved successfully"),
            @ApiResponse(responseCode = "404", description = "Failed to retrieve applications")
    })
    @GetMapping("/applications")
    public ResponseEntity<List<ApplicationCardDto>> getAllApplications() {
        Page<ApplicationCardDto> page = applicationService.list(Pageable.unpaged(), null, null);
        return ResponseEntity.ok(page.getContent());
    }

    @Operation(
            summary = "Get all active connectors",
            description = """
                Provides a list of currently active connectors from the integration catalog.
                
                The endpoint is intended for consumers that need to discover and verify
                available connectors. Returned connector data contains signed metadata
                that can be used to validate the authenticity and integrity of the catalog data.
                """
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Active connectors retrieved successfully")
    })
    @GetMapping("/connectors/active")
    public ResponseEntity<AllowedConnectorsListDto> getActiveConnectors() {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"active-connectors.json\"")
                .body(applicationService.listActiveConnectors());
    }

    @Operation(summary = "Get catalog connectors",
            description = "Returns connector bundles in ACTIVE lifecycle state for use in the publish form connector picker")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Catalog connectors retrieved successfully")
    })
    @GetMapping("/connectors/catalog")
    public ResponseEntity<List<CatalogConnectorDto>> getCatalogConnectors() {
        return ResponseEntity.ok(applicationService.listCatalogConnectors());
    }

    @Operation(summary = "Get available capabilities",
            description = "Returns a list of all available capability types")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Capabilities retrieved successfully")
    })
    @GetMapping("/capabilities")
    public ResponseEntity<List<CapabilityDto>> getCapabilities() {
        return ResponseEntity.ok(applicationService.getCapabilities());
    }

    @Operation(summary = "Get license types",
            description = "Returns every license a connector may be published under, with its display name")
    @ApiResponse(responseCode = "200", description = "License types retrieved successfully")
    @GetMapping("/license-types")
    public ResponseEntity<List<LicenseTypeDto>> getLicenseTypes() {
        return ResponseEntity.ok(Arrays.stream(ConnectorBundle.LicenseType.values())
                .map(license -> new LicenseTypeDto(license.name(), license.getDisplayName()))
                .toList());
    }

    @Operation(summary = "Get total downloads count",
            description = "Returns the total number of downloads across all applications")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Total downloads count retrieved successfully")
    })
    @GetMapping("/statistics/downloads-count")
    public ResponseEntity<Long> getTotalDownloadsCount() {
        return ResponseEntity.ok(applicationService.getTotalDownloadsCount());
    }

    @Operation(summary = "Get downloads count for an application",
            description = "Returns the total number of downloads for a specific application")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Application downloads count retrieved successfully")
    })
    @GetMapping("/applications/{applicationId}/downloads-count")
    public ResponseEntity<Long> getApplicationDownloadsCount(@PathVariable UUID applicationId) {
        return ResponseEntity.ok(applicationService.countDownloadsForApplication(applicationId));
    }

    @Operation(summary = "Verify bundle information after build")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Bundle verified successfully"),
            @ApiResponse(responseCode = "400", description = "Verification failed"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "409", description = "Connector class already exists for this bundle version")
    })
    @PostMapping("/upload/verify/{oid}")
    public ResponseEntity<Void> verify(@RequestBody VerifyBundleInformationForm verifyPayload, @PathVariable UUID oid) {
        try {
            applicationService.verify(oid, verifyPayload);
            return ResponseEntity.ok().build();
        } catch (IllegalArgumentException e) {
            log.warn("verify rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (ObjectAlreadyExist e) {
            log.warn("verify rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        } catch (Exception e) {
            log.error("verify failed: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    @Operation(summary = "Trigger building of connector")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Building successfully start")
    })
    @PostMapping("/upload/trigger-build/{oid}")
    public ResponseEntity<String> triggerBuild(@RequestBody TriggerBuildForm triggerBuildForm, @PathVariable UUID oid,
                                               Authentication authentication) {
        try {
            return ResponseEntity.status(HttpStatus.OK)
                    .body(applicationService.triggerBuild(oid, triggerBuildForm, authentication.getName()));
        } catch (IllegalArgumentException e) {
            log.warn("triggerBuild rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @Operation(summary = "Get integration methods for application",
            description = "Returns the integration methods of an application the caller may see: every ACTIVE "
                    + "one, and the ones not approved yet only to whoever may edit them")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Integration methods retrieved successfully"),
            @ApiResponse(responseCode = "404", description = "Application not found")
    })
    @GetMapping("/applications/{applicationId}/implementations")
    public ResponseEntity<List<ImplementationListItemDto>> getIntegrationMethodsByApplicationId(
            @PathVariable UUID applicationId, Authentication authentication) {
        String viewer = authentication != null ? authentication.getName() : null;
        List<ImplementationListItemDto> items = applicationService.getIntegrationMethodsByApplicationId(applicationId, viewer);
        return ResponseEntity.ok(items);
    }

    @Operation(summary = "Published integration methods with their support tier")
    @GetMapping("/integration-methods/tiers")
    public ResponseEntity<List<IntegrationMethodTierDto>> getSupportTiers() {
        return ResponseEntity.ok(applicationService.listSupportTiers());
    }

    @Operation(summary = "Mark an application as featured on the homepage, or not (superuser only)")
    @PutMapping("/applications/{appId}/featured")
    public ResponseEntity<Void> setApplicationFeatured(@PathVariable UUID appId, @RequestBody FeaturedDto dto) {
        applicationService.setFeatured(appId, dto.featured());
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "Update application details",
            description = "Updates the display name and/or description of an application. Superuser only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Application updated successfully"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Application not found")
    })
    @PutMapping("/applications/{appId}")
    public ResponseEntity<Void> updateApplication(@PathVariable UUID appId, @RequestBody UpdateApplicationDto dto) {
        try {
            applicationService.updateApplication(appId, dto);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            if (e.getMessage() != null && e.getMessage().contains("not found")) {
                log.warn("updateApplication rejected: {}", e.getMessage());
                throw ClientErrors.notFound(e);
            }
            log.error("updateApplication failed: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to update application: " + e.getMessage(), e);
        }
    }

    // ==================== Logo Endpoints ====================

    // Logo upload disabled until the legal matters around logos are finalised; uncomment to restore it.
    // @Operation(summary = "Upload application logo",
            // description = "Uploads a logo image for an application. Supported formats: PNG, JPEG, GIF, SVG, WebP")
    // @ApiResponses(value = {
            // @ApiResponse(responseCode = "200", description = "Logo uploaded successfully"),
            // @ApiResponse(responseCode = "400", description = "Invalid file (wrong type, too large, or empty)"),
            // @ApiResponse(responseCode = "404", description = "Application not found"),
            // @ApiResponse(responseCode = "500", description = "Failed to save logo file")
    // })
    // @PostMapping(value = "/applications/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    // public ResponseEntity<Void> uploadLogo(
            // @PathVariable UUID id,
            // @RequestParam("file") MultipartFile file,
            // Authentication authentication) {
        // try {
            // logoStorageService.saveLogo(id, file, authentication);
            // return ResponseEntity.ok().build();
        // } catch (ResponseStatusException ex) {
            // throw ex;
        // } catch (IllegalArgumentException ex) {
            // log.warn("uploadLogo rejected: {}", ex.getMessage());
            // throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        // } catch (RuntimeException ex) {
            // if (ex.getMessage() != null && ex.getMessage().contains("not found")) {
                // log.warn("uploadLogo rejected: {}", ex.getMessage());
                // throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage());
            // }
            // log.error("uploadLogo failed: {}", ex.getMessage(), ex);
            // throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    // "Failed to upload logo: " + ex.getMessage(), ex);
        // } catch (IOException ex) {
            // log.error("uploadLogo failed: {}", ex.getMessage(), ex);
            // throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    // "Failed to save logo file: " + ex.getMessage(), ex);
        // }
    // }

    @Operation(summary = "Upload tutorial file for an integration method",
            description = "Uploads a tutorial document (PDF, XML, JSON, YAML, TXT) for an integration method. Stored on disk; path saved to integration_method.file_path.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Tutorial uploaded successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid file (wrong type, too large, or empty)"),
            @ApiResponse(responseCode = "404", description = "Integration method not found"),
            @ApiResponse(responseCode = "500", description = "Failed to save tutorial file")
    })
    @PostMapping(value = "/integration-methods/{id}/tutorial", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> uploadTutorial(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {
        RequestParameters.uploadedFile(file);
        try {
            tutorialStorageService.saveTutorial(id, file, authentication);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            log.warn("uploadTutorial rejected: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (RuntimeException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("not found")) {
                log.warn("uploadTutorial rejected: {}", ex.getMessage());
                throw ClientErrors.notFound(ex);
            }
            log.error("uploadTutorial failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to upload tutorial: " + ex.getMessage(), ex);
        } catch (IOException ex) {
            log.error("uploadTutorial failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to save tutorial file: " + ex.getMessage(), ex);
        }
    }

    @Operation(summary = "Get application logo",
            description = "Returns the logo image for an application with proper Content-Type header")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Logo retrieved successfully"),
            @ApiResponse(responseCode = "304", description = "Logo not modified (ETag match)"),
            @ApiResponse(responseCode = "404", description = "Application or logo not found")
    })
    @GetMapping("/applications/{id}/logo")
    public ResponseEntity<byte[]> getLogo(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        Application application;
        try {
            application = applicationService.getApplication(id);
        } catch (RuntimeException ex) {
            log.warn("getLogo rejected: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found");
        }

        if (application.getLogoPath() == null || application.getLogoPath().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No logo available for this application");
        }

        byte[] logoBytes = logoStorageService.loadLogoBytes(application.getLogoPath());
        if (logoBytes == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Logo file not found on disk");
        }

        String etag = "\"" + application.getLogoPath().hashCode() + "-" + logoBytes.length + "\"";
        if (ifNoneMatch != null && ifNoneMatch.equals(etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }

        String contentType = detectContentType(application.getLogoPath());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(contentType));
        headers.setContentLength(logoBytes.length);
        headers.setCacheControl("public, max-age=86400");
        headers.setETag(etag);

        return new ResponseEntity<>(logoBytes, headers, HttpStatus.OK);
    }

    private String detectContentType(String logoPath) {
        if (logoPath == null) return "image/png";
        String lower = logoPath.toLowerCase();
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        return "image/png";
    }

    @Operation(summary = "Delete application logo",
            description = "Removes the logo file and clears the logo path from the application")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Logo deleted successfully"),
            @ApiResponse(responseCode = "404", description = "Application not found")
    })
    @DeleteMapping("/applications/{id}/logo")
    public ResponseEntity<Void> deleteLogo(@PathVariable UUID id, Authentication authentication) {
        try {
            logoStorageService.deleteLogo(id, authentication);
            return ResponseEntity.noContent().build();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("not found")) {
                log.warn("deleteLogo rejected: {}", ex.getMessage());
                throw ClientErrors.notFound(ex);
            }
            log.error("deleteLogo failed: {}", ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to delete logo: " + ex.getMessage(), ex);
        }
    }

    // ==================== Recently Used Applications ====================

    @Operation(summary = "Get recently used applications",
            description = "Returns a global list of recently used applications across all users")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Recently used applications retrieved successfully")
    })
    @GetMapping("/recently-used")
    public ResponseEntity<List<ApplicationDto>> getRecentlyUsed() {
        return ResponseEntity.ok(applicationService.getRecentlyUsedApplications());
    }

    @Operation(summary = "Record recently used application",
            description = "Records that an application was used, updating the global recently used list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Recorded successfully")
    })
    @PostMapping("/recently-used/{applicationId}")
    public ResponseEntity<Void> recordRecentlyUsed(
            @PathVariable UUID applicationId,
            Authentication authentication) {
        applicationService.recordRecentlyUsed(applicationId, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
