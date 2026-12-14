/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.dto.*;
import com.evolveum.midpoint.integration.catalog.dto.EditIntegrationMethodDto;
import com.evolveum.midpoint.integration.catalog.exception.ConnectorSigningException;
import com.evolveum.midpoint.integration.catalog.mapper.ApplicationMapper;
import com.evolveum.midpoint.integration.catalog.configuration.GithubProperties;
import com.evolveum.midpoint.integration.catalog.configuration.JenkinsProperties;
import com.evolveum.midpoint.integration.catalog.form.ContinueForm;
import com.evolveum.midpoint.integration.catalog.form.FailForm;
import com.evolveum.midpoint.integration.catalog.form.SearchForm;
import com.evolveum.midpoint.integration.catalog.mapper.ConnectorMapper;
import com.evolveum.midpoint.integration.catalog.object.*;
import com.evolveum.midpoint.integration.catalog.repository.*;
import com.evolveum.midpoint.integration.catalog.repository.adapter.ApplicationReadPort;

import jakarta.persistence.criteria.Join;
import com.evolveum.midpoint.integration.catalog.util.RepositoryUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Created by Dominik.
 */
@Slf4j
@Service
public class ApplicationService {

    private static final int RECENTLY_USED_KEPT = 10;

    private final ApplicationRepository applicationRepository;
    private final ApplicationTagRepository applicationTagRepository;
    private final CountryOfOriginRepository countryOfOriginRepository;
    private final IntegrationMethodRepository integrationMethodRepository;
    private final IntegrationMethodTypeRepository integrationMethodTypeRepository;
    private final MidpointVersionRepository midpointVersionRepository;
    private final GithubProperties githubProperties;
    private final JenkinsProperties jenkinsProperties;
    private final DownloadRepository downloadRepository;
    private final RequestRepository requestRepository;
    private final VoteRepository voteRepository;
    private final ApplicationReadPort applicationReadPort;
    private final ApplicationMapper applicationMapper;
    private final ConnectorMapper connectorMapper;
    private final ConnectorBundleRepository connectorBundleRepository;
    private final ApplicationApplicationTagRepository applicationApplicationTagRepository;
    private final ApplicationTagService applicationTagService;
    private final RecentlyUsedApplicationRepository recentlyUsedApplicationRepository;
    private final RequestVotingService requestVotingService;
    private final ConnectorDownloadService connectorDownloadService;
    private final BuildCallbackService buildCallbackService;
    private final ConnectorUploadService connectorUploadService;
    private final CapabilityRepository capabilityRepository;
    private final ConnectorVersionRepository connectorVersionRepository;
    private final ConnectorRepository connectorRepository;
    private final AuthService authService;
    private final OrganizationService organizationService;
    private final OwnershipService ownershipService;
    private final ConnectorTagRepository connectorTagRepository;
    private final SupportTicketService supportTicketService;

    public ApplicationService(ApplicationRepository applicationRepository,
                              ApplicationTagRepository applicationTagRepository,
                              CountryOfOriginRepository countryOfOriginRepository,
                              IntegrationMethodRepository integrationMethodRepository,
                              IntegrationMethodTypeRepository integrationMethodTypeRepository,
                              MidpointVersionRepository midpointVersionRepository,
                              ConnectorBundleRepository connectorBundleRepository,
                              GithubProperties githubProperties,
                              JenkinsProperties jenkinsProperties,
                              DownloadRepository downloadRepository,
                              RequestRepository requestRepository,
                              VoteRepository voteRepository,
                              ApplicationReadPort applicationReadPort,
                              ApplicationMapper applicationMapper, ConnectorMapper connectorMapper,
                              ApplicationApplicationTagRepository applicationApplicationTagRepository,
                              ApplicationTagService applicationTagService,
                              RequestVotingService requestVotingService,
                              ConnectorDownloadService connectorDownloadService,
                              BuildCallbackService buildCallbackService,
                              ConnectorUploadService connectorUploadService,
                              RecentlyUsedApplicationRepository recentlyUsedApplicationRepository,
                              CapabilityRepository capabilityRepository,
                              ConnectorVersionRepository connectorVersionRepository,
                              ConnectorRepository connectorRepository,
                              AuthService authService,
                              OrganizationService organizationService,
                              OwnershipService ownershipService,
                              ConnectorTagRepository connectorTagRepository,
                              SupportTicketService supportTicketService) {
        this.supportTicketService = supportTicketService;
        this.organizationService = organizationService;
        this.connectorTagRepository = connectorTagRepository;
        this.ownershipService = ownershipService;
        this.applicationRepository = applicationRepository;
        this.applicationTagRepository = applicationTagRepository;
        this.countryOfOriginRepository = countryOfOriginRepository;
        this.integrationMethodRepository = integrationMethodRepository;
        this.integrationMethodTypeRepository = integrationMethodTypeRepository;
        this.midpointVersionRepository = midpointVersionRepository;
        this.githubProperties = githubProperties;
        this.jenkinsProperties = jenkinsProperties;
        this.downloadRepository = downloadRepository;
        this.requestRepository = requestRepository;
        this.voteRepository = voteRepository;
        this.applicationReadPort = applicationReadPort;
        this.applicationMapper = applicationMapper;
        this.connectorBundleRepository = connectorBundleRepository;
        this.connectorMapper = connectorMapper;
        this.applicationApplicationTagRepository = applicationApplicationTagRepository;
        this.applicationTagService = applicationTagService;
        this.requestVotingService = requestVotingService;
        this.connectorDownloadService = connectorDownloadService;
        this.buildCallbackService = buildCallbackService;
        this.connectorUploadService = connectorUploadService;
        this.recentlyUsedApplicationRepository = recentlyUsedApplicationRepository;
        this.capabilityRepository = capabilityRepository;
        this.connectorVersionRepository = connectorVersionRepository;
        this.connectorRepository = connectorRepository;
        this.authService = authService;
    }

    public Application getApplication(UUID uuid) {
        return applicationRepository.findById(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found with id: " + uuid));
    }

    public List<ApplicationTagDto> getApplicationTags() {
        return applicationTagRepository.findAll().stream()
                .map(tag -> new ApplicationTagDto(
                        tag.getId(),
                        tag.getName(),
                        tag.getDisplayName(),
                        tag.getTagType() != null ? tag.getTagType().name() : null
                ))
                .toList();
    }

    public List<IntegrationMethodType> getIntegrationMethodTypes() {
        return integrationMethodTypeRepository.findAll(Sort.by("id"));
    }

    public List<MidpointVersionDto> getMidpointVersions() {
        return midpointVersionRepository.findAll().stream()
                .map(v -> new MidpointVersionDto(v.getId(), v.getVersion(), v.getVersionName(), v.isCurrent()))
                .toList();
    }

    public List<CategoryCountDto> getCategoryCounts() {
        return applicationTagRepository.findByTagType(ApplicationTag.ApplicationTagType.CATEGORY).stream()
                .map(tag -> new CategoryCountDto(
                        tag.getDisplayName(),
                        (long) tag.getApplicationApplicationTags().size()))
                .toList();
    }

    public List<CountryOfOrigin> getCountriesOfOrigin() {
        return countryOfOriginRepository.findAll();
    }

    /**
     * Whether the given connector version already exists in the catalog on another connector with
     * the same identity (bundle name + class name). Duplicate versions are never blocked — the
     * connector version must match the Maven artifact, so it is the reviewer's call; this check
     * only feeds the warning telling them a matching version exists and should be reused.
     */
    public boolean checkConnectorVersionExists(String bundleName, String className, String version,
                                               Integer excludeConnectorId) {
        if (bundleName == null || bundleName.isBlank() || version == null || version.isBlank()) return false;
        String normalizedClassName = (className == null || className.isBlank()) ? null : className.trim();
        return connectorVersionRepository.existsDuplicateVersion(
                bundleName.trim(), normalizedClassName, version.trim(), excludeConnectorId);
    }

    public List<CapabilityDto> getCapabilities() {
        return capabilityRepository.findAll().stream()
                .sorted(java.util.Comparator.comparingInt(c -> c.getDisplayOrder() != null ? c.getDisplayOrder() : 0))
                .map(c -> new CapabilityDto(c.getName(), c.getGlobality(), c.getDisplayOrder(),
                        c.isOfferedForMethod()))
                .toList();
    }

    @Transactional
    public String uploadIntegration(UploadIntegrationDto dto, String username) {
        log.info("uploadIntegration");
        limitApplicationTags(dto.application(), username);
        if (dto.connector() != null && dto.connector().existingConnectorId() != null) {
            assertMayLinkConnector(username, dto.connector().existingConnectorId());
        }
        return connectorUploadService.uploadIntegration(dto, username);
    }

    /**
     * Tags are for a superuser to curate. A contributor's publish keeps the ones the wizard sets on a
     * new application, never Featured, and leaves an existing application's tags alone; origins stay
     * open to every contributor.
     */
    private void limitApplicationTags(Application application, String username) {
        if (application == null || application.getTags() == null || authService.isSuperuser(username)) {
            return;
        }
        application.setTags(application.getId() != null ? List.of() : application.getTags().stream()
                .filter(tag -> tag == null || !(ApplicationTag.FEATURED.equalsIgnoreCase(tag.name())
                        && ApplicationTag.ApplicationTagType.COMMON.name().equalsIgnoreCase(tag.tagType())))
                .toList());
    }

    /**
     * A method may link a connector that is published, or one the caller may edit; somebody else's
     * draft or rejected connector stays theirs.
     */
    private void assertMayLinkConnector(String username, Integer connectorId) {
        Connector connector = connectorRepository.findById(connectorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Connector not found: " + connectorId));
        boolean published = connector.getConnectorVersions() != null && connector.getConnectorVersions().stream()
                .anyMatch(cv -> cv.getLifecycleState() == LifecycleType.ACTIVE);
        if (!published && !authService.canEdit(username, LifecycleType.IN_REVIEW, connector.getAuthor(), connector.getMaintainer())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not allowed to use this connector.");
        }
    }

    @Transactional
    public String editIntegrationMethod(UUID methodId, String currentRevision, EditIntegrationMethodDto dto,
                                        String username) {
        log.info("editIntegrationMethod methodId={} revision={}", methodId, currentRevision);
        authService.assertCanEditMethod(username, methodId, currentRevision);
        return connectorUploadService.editIntegrationMethod(methodId, currentRevision, dto);
    }

    @Transactional
    public void startReviewIntegrationMethod(UUID methodId, String revision, String username) {
        log.info("startReviewIntegrationMethod methodId={} revision={}", methodId, revision);
        // Starting a review is a superuser-only action, mirroring approve/reject (the client already
        // restricts it to superusers; this is the server-side enforcement).
        if (!authService.isSuperuser(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a superuser may start a review of an integration method.");
        }
        connectorUploadService.startReviewIntegrationMethod(methodId, revision, username);
    }

    @Transactional
    public void stopReviewIntegrationMethod(UUID methodId, String revision, String username) {
        log.info("stopReviewIntegrationMethod methodId={} revision={}", methodId, revision);
        // Stopping a review is a superuser-only action, mirroring start-review.
        if (!authService.isSuperuser(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a superuser may stop a review of an integration method.");
        }
        connectorUploadService.stopReviewIntegrationMethod(methodId, revision, username);
    }

    @Transactional
    public void approveIntegrationMethod(UUID methodId, String revision, String username) {
        log.info("approveIntegrationMethod methodId={} revision={}", methodId, revision);
        // Approving a revision is a superuser-only action (the client already restricts it to
        // superusers; this is the server-side enforcement).
        if (!authService.isSuperuser(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a superuser may publish an integration method.");
        }
        // The same list the approval dialog blocks on, so the server enforces what the dialog shows.
        List<ConnectorWithoutDownloadDto> unbuilt = getConnectorsWithoutDownloadInfo(methodId, revision);
        if (!unbuilt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Connectors without build information (no artifact URL): " + unbuilt.stream()
                            .map(ConnectorWithoutDownloadDto::connectorName)
                            .distinct()
                            .collect(Collectors.joining(", ")));
        }
        // The support ticket gate the dialog shows, also enforced here so a direct POST can't skip it.
        SupportTicketDto ticket = supportTicketService.getStatusOfWorkPackage(methodId, revision, username);
        if (!ticket.approvalReady()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ticket.error() != null ? ticket.error()
                    : "Support ticket #" + ticket.ticketId() + " is " + ticket.status()
                    + "; approval unlocks once the review is finished in the support portal.");
        }
        connectorUploadService.approveIntegrationMethod(methodId, revision, username);
    }

    @Transactional
    public void rejectIntegrationMethod(UUID methodId, String revision, String username) {
        log.info("rejectIntegrationMethod methodId={} revision={}", methodId, revision);
        if (!authService.isSuperuser(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a superuser may reject an integration method.");
        }
        // The same status gate the rejection dialog shows, also enforced here so a direct POST can't skip it.
        SupportTicketDto ticket = supportTicketService.getStatusOfWorkPackage(methodId, revision, username);
        if (!ticket.rejectionReady()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ticket.error() != null ? ticket.error()
                    : "Support ticket #" + ticket.ticketId() + " is " + ticket.status()
                    + "; rejection unlocks once the ticket reaches the configured status in the support portal.");
        }
        connectorUploadService.rejectIntegrationMethod(methodId, revision, username);
    }

    /** Whoever may edit the revision may withdraw it; returns whether its application went too. */
    @Transactional
    public boolean cancelIntegrationMethod(UUID methodId, String revision, String username) {
        log.info("cancelIntegrationMethod methodId={} revision={}", methodId, revision);
        authService.assertCanEditMethod(username, methodId, revision);
        return connectorUploadService.cancelIntegrationMethod(methodId, revision, username);
    }

    @Transactional
    public String addConnectorToIntegrationMethod(UUID methodId, String revision,
                                                  AddConnectorDto dto, String username) {
        log.info("addConnectorToIntegrationMethod methodId={} revision={}", methodId, revision);
        authService.assertCanEditMethod(username, methodId, revision);
        if (dto.existingConnectorId() != null) {
            assertMayLinkConnector(username, dto.existingConnectorId());
        }
        return connectorUploadService.addConnectorToIntegrationMethod(methodId, revision, dto, username);
    }

    @Transactional
    public void updateConnector(UUID methodId, String revision, Integer connectorId, EditConnectorDto dto,
                                String username) {
        log.info("updateConnector methodId={} revision={} connectorId={}", methodId, revision, connectorId);
        // A connector is gated on its own maintainer, not the IM's: the IM maintainer must not
        // be able to edit a connector maintained by someone else (a superuser still can).
        authService.assertCanEditConnector(username, methodId, revision, connectorId);
        connectorUploadService.updateConnector(methodId, revision, connectorId, dto, username);
    }

    @Transactional
    public void deleteConnectorFromIntegrationMethod(UUID methodId, String revision, Integer connectorId,
                                                     String username) {
        log.info("deleteConnectorFromIntegrationMethod methodId={} revision={} connectorId={}", methodId, revision, connectorId);
        authService.assertCanEditMethod(username, methodId, revision);
        connectorUploadService.deleteConnectorFromIntegrationMethod(methodId, revision, connectorId);
    }

    @Transactional
    public void updateConnectorCompatibility(UUID methodId, String revision, Integer connectorId,
                                             String connectorVersionFrom, String connectorVersionTo,
                                             String username) {
        log.info("updateConnectorCompatibility methodId={} revision={} connectorId={} from={} to={}",
                methodId, revision, connectorId, connectorVersionFrom, connectorVersionTo);
        authService.assertCanEditMethod(username, methodId, revision);
        connectorUploadService.updateConnectorCompatibility(methodId, revision, connectorId,
                connectorVersionFrom, connectorVersionTo);
    }

    /**
     * The midPoint versions the method runs on, oldest first: the ones its download can be built for,
     * each connector in the version that works with it. Empty for a method the viewer cannot see.
     */
    @Transactional(readOnly = true)
    public List<Integer> getSupportedMidpointVersionIds(UUID methodId, String revision, String viewer) {
        return integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .filter(method -> authService.canView(viewer, method))
                .map(method -> ApplicationMapper.supportedMidpointVersionIds(method,
                        midpointVersionRepository.findAll().stream().map(MidpointVersion::getId).sorted().toList()))
                .orElseGet(List::of);
    }

    @Transactional(readOnly = true)
    public List<ImplementationListItemDto> getConnectorsForIntegrationMethod(UUID methodId, String revision,
                                                                             String viewer) {
        return integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .filter(method -> authService.canView(viewer, method))
                .map(applicationMapper::mapConnectorsForMethod)
                .orElseGet(List::of);
    }

    @Transactional
    public void successBuild(UUID oid, ContinueForm continueForm) {
        log.info("successBuild oid={}", oid);
        buildCallbackService.successBuild(oid, continueForm);
    }

    @Transactional
    public void failBuild(UUID oid, FailForm failForm) {
        log.info("failBuild oid={}", oid);
        buildCallbackService.failBuild(oid, failForm);
    }

    @Transactional(readOnly = true)
    public Page<ApplicationCardDto> searchApplication(SearchForm searchForm, int page, int size) {
        Specification<Application> spec = (root, query, cb) -> cb.conjunction();

        if (searchForm.getKeyword() != null && !searchForm.getKeyword().isBlank()) {
            String likePattern = "%" + searchForm.getKeyword().toLowerCase() + "%";
            spec = spec.and((root, query, cb) ->
                    cb.or(
                            cb.like(cb.lower(root.get("name")), likePattern),
                            cb.like(cb.lower(root.get("displayName")), likePattern),
                            cb.like(cb.lower(root.get("description")), likePattern)
                    ));
        }

        if (searchForm.getLifecycleState() != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("lifecycleState"), searchForm.getLifecycleState()));
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by("id").ascending());
        return applicationRepository.findAll(spec, pageable).map(applicationMapper::toCardDto);
    }

    /**
     * Pages only the methods {@code viewer} (null when anonymous) may see, so a hidden revision
     * neither shows up nor shifts the page boundaries.
     */
    @Transactional(readOnly = true)
    public Page<IntegrationMethodDto> searchIntegrationMethods(SearchForm searchForm, int page, int size,
                                                               String viewer) {
        Specification<IntegrationMethod> spec = (root, query, cb) -> cb.conjunction();

        if (searchForm.getMaintainer() != null && !searchForm.getMaintainer().isBlank()) {
            // An item maintained by an organization carries no maintainer username, so the
            // search has to match the organization's name as well as the username.
            String pattern = "%" + searchForm.getMaintainer().toLowerCase() + "%";
            List<String> organizationNames = organizationService.idsOfNamesContaining(searchForm.getMaintainer());
            spec = spec.and((root, query, cb) -> {
                Join<IntegrationMethod, Maintainer> maintainerJoin =
                        root.join("maintainers");

                var byUsername = cb.like(cb.lower(maintainerJoin.get("username")), pattern);
                if (organizationNames.isEmpty()) {
                    return byUsername;
                }
                Join<Maintainer, Organization> organizationJoin =
                        maintainerJoin.join("organizations");

                return cb.or(byUsername, organizationJoin.get("name").in(organizationNames));
            });
        }

        if (searchForm.getLifecycleState() != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("lifecycleState"), searchForm.getLifecycleState()));
        }

        if (searchForm.getApplicationId() != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("application").get("id"), searchForm.getApplicationId()));
        }

        // canView is not expressible as a query, so the visible methods are paged in memory.
        List<IntegrationMethod> visible = integrationMethodRepository.findAll(spec, Sort.by("id").ascending()).stream()
                .filter(method -> authService.canView(viewer, method))
                .toList();
        Pageable pageable = PageRequest.of(page, size);
        int from = (int) Math.min(pageable.getOffset(), visible.size());
        int to = Math.min(from + size, visible.size());
        return new PageImpl<>(applicationMapper.mapIntegrationMethods(visible.subList(from, to), viewer),
                pageable, visible.size());
    }

    public List<Vote> getVotes() {
        return requestVotingService.getVotes();
    }

    public List<Request> getRequests() {
        return requestVotingService.getRequests();
    }

    @Transactional
    public Request createRequestFromForm(RequestFormDto dto, String requester) {
        log.info("createRequestFromForm");
        return requestVotingService.createRequestFromForm(dto, requester);
    }

    public Optional<Request> getRequest(Long id) {
        return requestVotingService.getRequest(id);
    }

    public Optional<Request> getRequestForApplication(UUID appId) {
        return requestVotingService.getRequestForApplication(appId);
    }

    public Vote submitVote(Long requestId, String voter) {
        log.info("submitVote requestId={}", requestId);
        return requestVotingService.submitVote(requestId, voter);
    }

    public long getVoteCount(Long requestId) {
        return requestVotingService.getVoteCount(requestId);
    }

    public boolean hasUserVoted(Long requestId, String voter) {
        return requestVotingService.hasUserVoted(requestId, voter);
    }

    /** The requester may cancel their own request; a superuser may cancel any. */
    public void cancelRequest(Long requestId, String username) {
        log.info("cancelRequest requestId={}", requestId);
        Request request = requestVotingService.getRequest(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Request not found: " + requestId));
        boolean isRequester = request.getRequester() != null
                && request.getRequester().equalsIgnoreCase(username);
        if (!isRequester && !authService.isSuperuser(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the requester or a superuser may cancel this request");
        }
        requestVotingService.cancelRequest(requestId);
    }

    public void recordMethodDownload(UUID methodId, String revision, Integer midpointVersionId, String ip, String userAgent) {
        connectorDownloadService.recordMethodDownload(methodId, revision, midpointVersionId, ip, userAgent);
    }

    public List<ApplicationDto> getAllApplications() {
        return applicationRepository.findAll().stream()
                .map(app -> {
                    Long requestId = null;
                    Long voteCount = null;
                    if (app.getLifecycleState() == Application.ApplicationLifecycleType.REQUESTED) {
                        Optional<Request> request = requestVotingService.getRequestForApplication(app.getId());
                        if (request.isPresent()) {
                            requestId = request.get().getId();
                            voteCount = requestVotingService.getVoteCount(requestId);
                        }
                    }
                    return applicationMapper.mapToApplicationDto(app, null, null, requestId, voteCount);
                })
                .toList();
    }

    public Page<ApplicationCardDto> list(Pageable pageable, String q, Boolean featured) {
        Page<Application> page;
        if (featured != null && featured) {
            page = applicationReadPort.findFeatured(pageable);
        } else if (q != null && !q.isBlank()) {
            page = applicationReadPort.searchByName(q.trim(), pageable);
        } else {
            page = applicationReadPort.findAll(pageable);
        }
        return page.map(applicationMapper::toCardDto);
    }

    /**
     * Retrieves all active connectors from the integration catalog and maps them to signed connector DTOs.
     *
     * Only connectors with at least one version in {@link LifecycleType#ACTIVE} state are included.
     * Each connector is transformed into a signed DTO before being returned.
     *
     * @return a list of allowed active connectors wrapped in {@link AllowedConnectorsListDto}
     * @throws ConnectorSigningException if signing of connector data fails
     */
    public AllowedConnectorsListDto listActiveConnectors() {
        List<SignedActiveConnectorDto> list = connectorRepository.findDistinctByConnectorVersionsLifecycleState(LifecycleType.ACTIVE)
                .stream()
                .map(connector -> {
                    try {
                        return connectorMapper.toActiveConnectorDto(connector);
                    } catch (Exception e) {
                        throw new ConnectorSigningException("Failed to sign connector data", e);
                    }
                })
                .toList();

        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MM/dd/yyyy hh:mm:ss a", Locale.ENGLISH);

        return new AllowedConnectorsListDto(
                new SignedActiveConnectorsListDto(
                        "Connectors from Integration catalog " + now.format(formatter),
                        list));
    }

    @Transactional(readOnly = true)
    public List<CatalogConnectorDto> listCatalogConnectors() {
        Set<Integer> activeConnectorIds = integrationMethodRepository.findByLifecycleState(LifecycleType.ACTIVE).stream()
                .flatMap(m -> m.getConnectors().stream())
                .map(IntegrationMethodConnector::getConnector)
                .filter(Objects::nonNull)
                .map(Connector::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        return connectorBundleRepository.findByLifecycleState(LifecycleType.ACTIVE).stream()
                .flatMap(bundle -> {
                    ConnectorBundleVersion latest = bundle.getBundleVersions().stream()
                            .max(java.util.Comparator.comparingInt(ConnectorBundleVersion::getId))
                            .orElse(null);
                    return bundle.getConnectors().stream()
                            .filter(c -> activeConnectorIds.contains(c.getId()))
                            .map(connector -> new CatalogConnectorDto(
                                    bundle.getId(),
                                    connector.getId(),
                                    connector.getDisplayName(),
                                    connector.getDescription(),
                                    applicationMapper.latestPublishedConnectorVersion(connector),
                                    bundle.getDisplayName(),
                                    ownershipService.toDto(connector.getMaintainer()),
                                    ownershipService.maintainerLabel(connector),
                                    bundle.getLicense() != null ? bundle.getLicense().name() : null,
                                    latest != null && latest.getBuildFramework() != null
                                            ? latest.getBuildFramework().name() : null,
                                    bundle.getFramework() != null ? bundle.getFramework().name() : null,
                                    bundle.getProjectHomepage(),
                                    latest != null ? latest.getBrowseLink() : null,
                                    bundle.getGitCloneUrl(),
                                    bundle.getTicketingLink(),
                                    latest != null ? latest.getCommitTag() : null,
                                    latest != null ? latest.getPathToProject() : null,
                                    connector.getFullyQualifiedClassName(),
                                    applicationMapper.mapLatestPublishedConnectorVersionCapabilities(connector),
                                    applicationMapper.mapConnectorTags(connector),
                                    ApplicationMapper.versionMidpointRanges(connector)
                            ));
                })
                .toList();
    }

    @Transactional
    public void verify(UUID uuid, VerifyBundleInformationForm verifyPayload) {
        log.info("verify oid={}", uuid);
        buildCallbackService.verify(uuid, verifyPayload);
    }

    /**
     * A build produces one artifact, so it is started for the connector version's bundle version — every
     * connector class on it is built by that single run.
     */
    @Transactional
    public String triggerBuild(UUID oid, TriggerBuildForm triggerBuildForm, String username) {
        log.info("triggerBuild oid={}", oid);
        authService.assertCanEditMethod(username, oid, triggerBuildForm.getIntegrationMethodRevision());
        ConnectorVersion connectorVersion = RepositoryUtil.findConnectorVersion(
                triggerBuildForm.getConnectorVersionId(),
                triggerBuildForm.getConnectorVersionRevision(),
                connectorVersionRepository);
        IntegrationMethod integrationMethod = RepositoryUtil.findIntegrationMethod(
                oid,
                triggerBuildForm.getIntegrationMethodRevision(),
                integrationMethodRepository);
        // Owning the method must not let the caller build a connector it does not link.
        boolean linked = connectorVersion.getConnector() != null && integrationMethod.getConnectors().stream()
                .anyMatch(link -> link.getConnector() != null
                        && Objects.equals(link.getConnector().getId(), connectorVersion.getConnector().getId()));
        if (!linked) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Connector version " + connectorVersion.getId() + " is not a connector of this integration method.");
        }

        ConnectorBundleVersion bundleVersion = connectorVersion.getConnectorBundleVersion();
        if (bundleVersion == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Connector version " + connectorVersion.getId() + " has no bundle version to build.");
        }
        // Its build could never report back: such a connector's versions refuse a download link.
        if (connectorVersion.getConnector() != null
                && connectorVersion.getConnector().hasTag(ConnectorTag.ARTIFACT_URLLESS)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The connector is published without an artifact URL; it is not built.");
        }
        return connectorUploadService.triggerJenkinsPipeline(bundleVersion, integrationMethod);
    }

    @Transactional(readOnly = true)
    public List<ImplementationListItemDto> getIntegrationMethodsByApplicationId(UUID applicationId, String viewer) {
        return integrationMethodRepository.findByApplicationId(applicationId).stream()
                .filter(method -> authService.canView(viewer, method))
                .map(applicationMapper::mapToIntegrationMethodListItemDto)
                .filter(dto -> dto != null)
                .toList();
    }

    public List<ApplicationDto> getRecentlyUsedApplications() {
        return recentlyUsedApplicationRepository.findAllByOrderByIdDesc().stream()
                .map(RecentlyUsedApplication::getApplicationId)
                .distinct()
                .limit(9)
                .map(id -> applicationRepository.findById(id).orElse(null))
                .filter(app -> app != null)
                .map(app -> applicationMapper.mapToApplicationDto(app, null, null, null, null))
                .toList();
    }

    /**
     * The list is shared by all users, so an application keeps one row whoever opened it, and only the
     * newest {@link #RECENTLY_USED_KEPT} rows are kept.
     */
    @Transactional
    public void recordRecentlyUsed(UUID applicationId, String username) {
        recentlyUsedApplicationRepository.deleteByApplicationId(applicationId);
        recentlyUsedApplicationRepository.flush();
        RecentlyUsedApplication entry = new RecentlyUsedApplication()
                .setUsername(username)
                .setApplicationId(applicationId);
        recentlyUsedApplicationRepository.saveAndFlush(entry);
        recentlyUsedApplicationRepository.deleteAllButNewest(RECENTLY_USED_KEPT);
    }

    public long getTotalDownloadsCount() {
        return downloadRepository.count();
    }

    public long countDownloadsForApplication(UUID applicationId) {
        return applicationRepository.findById(applicationId)
                .map(app -> {
                    if (app.getIntegrationMethods() == null) return 0L;
                    return app.getIntegrationMethods().stream()
                            .flatMap(m -> m.getConnectors().stream())
                            .map(IntegrationMethodConnector::getConnector)
                            .filter(Objects::nonNull)
                            .flatMap(c -> c.getConnectorVersions().stream())
                            .map(ConnectorVersion::getConnectorBundleVersion)
                            .filter(Objects::nonNull)
                            .distinct()
                            .mapToLong(downloadRepository::countByConnectorBundleVersion)
                            .sum();
                })
                .orElse(0L);
    }

    /**
     * Returns connectors linked to a specific integration method revision that do NOT have
     * download information (no artifactUrl set on the ConnectorBundleVersion). These are
     * connectors that were added but the Jenkins build was never triggered (or did not
     * complete successfully with upload/verify and upload/continue callbacks).
     */
    @Transactional(readOnly = true)
    public List<ConnectorWithoutDownloadDto> getConnectorsWithoutDownloadInfo(UUID methodId, String revision) {
        return integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .map(method -> {
                    List<ConnectorWithoutDownloadDto> result = new ArrayList<>();
                    if (method.getConnectors() != null) {
                        for (IntegrationMethodConnector imc : method.getConnectors()) {
                            Connector connector = imc.getConnector();
                            if (connector == null || connector.getConnectorVersions() == null || connector.getConnectorVersions().isEmpty()) {
                                continue;
                            }
                            // Marked as published without an artifact: there is no download link to wait for.
                            if (connector.hasTag(ConnectorTag.ARTIFACT_URLLESS)) {
                                continue;
                            }
                            // Only the versions this review is about: a published one's build is not the
                            // reviewer's business, and start-review moves a submitted row to REVIEWING,
                            // so both under-review states have to count.
                            for (ConnectorVersion connectorVersion : connector.getConnectorVersions()) {
                                if (!ConnectorUploadService.UNDER_REVIEW.contains(connectorVersion.getLifecycleState())) {
                                    continue;
                                }
                                ConnectorBundleVersion bundleVersion = connectorVersion.getConnectorBundleVersion();
                                // Check if artifactUrl is missing (build was not triggered or did not complete)
                                if (bundleVersion == null || bundleVersion.getArtifactUrl() == null || bundleVersion.getArtifactUrl().isBlank()) {
                                    result.add(new ConnectorWithoutDownloadDto(
                                            connector.getId(),
                                            connector.getDisplayName() != null ? connector.getDisplayName() : connector.getFullyQualifiedClassName(),
                                            connector.getFullyQualifiedClassName(),
                                            connector.getConnectorBundle() != null ? connector.getConnectorBundle().getBundleName() : null,
                                            bundleVersion != null ? bundleVersion.getBundleVersion() : null,
                                            String.valueOf(connectorVersion.getId()),
                                            connectorVersion.getRevision(),
                                            methodId,
                                            revision,
                                            connector.isNeverPublished()
                                    ));
                                }
                            }
                        }
                    }
                    return result;
                })
                .orElseGet(List::of);
    }

    /**
     * Updates the display name and/or description of an application.
     * Only superusers are allowed to perform this operation.
     */
    @Transactional
    public Application updateApplication(UUID applicationId, UpdateApplicationDto dto) {
        log.info("updateApplication applicationId={}", applicationId);
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new RuntimeException("Application not found with id: " + applicationId));
        if (dto.displayName() != null && !dto.displayName().isBlank()) {
            application.setDisplayName(dto.displayName());
        }
        if (dto.description() != null) {
            application.setDescription(dto.description());
        }
        return applicationRepository.save(application);
    }

    /**
     * Sets the superuser-set tags of a connector: swaps its tier tag (null clears it) and adds or
     * removes the obsolete tag. Its pending edit clones follow, since a version-bump approval replaces
     * the connector with one of them. The two are independent: a connector users should migrate away
     * from can stay supported in the meantime.
     */
    @Transactional
    public void setConnectorTags(Integer connectorId, SupportTier tier, boolean obsolete) {
        log.info("setConnectorTags connectorId={} tier={} obsolete={}", connectorId, tier, obsolete);
        Connector connector = connectorRepository.findById(connectorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Connector not found: " + connectorId));
        List<ConnectorTag> wanted = new ArrayList<>();
        if (tier != null) {
            wanted.add(tagByName(tier.tagName()));
        }
        if (obsolete) {
            wanted.add(tagByName(ConnectorTag.OBSOLETE));
        }
        replaceManagedTags(connector, wanted);
        connectorRepository.findByClonedFrom(connectorId).forEach(clone -> replaceManagedTags(clone, wanted));
    }

    private ConnectorTag tagByName(String name) {
        return connectorTagRepository.findByName(name)
                .orElseThrow(() -> new IllegalStateException("No connector_tag row for " + name));
    }

    /** Replaces the tier and obsolete tags of the connector with {@code wanted}; its other tags stay. */
    private void replaceManagedTags(Connector connector, List<ConnectorTag> wanted) {
        if (connector.getConnectorConnectorTags() == null) {
            connector.setConnectorConnectorTags(new HashSet<>());
        }
        Set<ConnectorConnectorTag> links = connector.getConnectorConnectorTags();
        links.removeIf(link -> link.getConnectorTag() != null
                && (SupportTier.fromTagName(link.getConnectorTag().getName()) != null
                    || ConnectorTag.OBSOLETE.equals(link.getConnectorTag().getName())));
        for (ConnectorTag tag : wanted) {
            ConnectorConnectorTag link = new ConnectorConnectorTag();
            link.setConnector(connector);
            link.setConnectorTag(tag);
            links.add(link);
        }
        connectorRepository.save(connector);
    }

    /** Every published method with its tier, for the support-tier overview; the grouping is the page's. */
    @Transactional(readOnly = true)
    public List<IntegrationMethodTierDto> listSupportTiers() {
        return integrationMethodRepository.findByLifecycleState(LifecycleType.ACTIVE).stream()
                .filter(m -> m.getApplication() != null)
                .map(m -> new IntegrationMethodTierDto(
                        m.getApplication().getId(),
                        m.getApplication().getDisplayName(),
                        m.getId(),
                        m.getRevision(),
                        m.getDisplayName(),
                        m.supportTier(),
                        !m.linkedConnectors().isEmpty()))
                .toList();
    }

    @Transactional
    public void setFeatured(UUID applicationId, boolean featured) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Application not found with id: " + applicationId));
        applicationTagService.setFeatured(application, featured);
        applicationRepository.save(application);
    }
}
