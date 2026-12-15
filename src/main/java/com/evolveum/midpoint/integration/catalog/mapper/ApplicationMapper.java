/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.mapper;

import com.evolveum.midpoint.integration.catalog.configuration.OpenProjectProperties;
import com.evolveum.midpoint.integration.catalog.dto.*;
import com.evolveum.midpoint.integration.catalog.object.*;
import com.evolveum.midpoint.integration.catalog.repository.CapabilityRepository;
import com.evolveum.midpoint.integration.catalog.repository.DownloadRepository;
import com.evolveum.midpoint.integration.catalog.repository.MidpointVersionRepository;
import com.evolveum.midpoint.integration.catalog.repository.RequestRepository;
import com.evolveum.midpoint.integration.catalog.repository.VoteRepository;
import com.evolveum.midpoint.integration.catalog.service.AuthService;
import com.evolveum.midpoint.integration.catalog.service.OwnershipService;
import com.evolveum.midpoint.integration.catalog.util.ConnectorVersions;
import com.evolveum.midpoint.integration.catalog.util.MidpointRanges;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Stream;

@Component
public class ApplicationMapper {

    private final RequestRepository requestRepository;
    private final VoteRepository voteRepository;
    private final DownloadRepository downloadRepository;
    private final OwnershipService ownershipService;
    private final MidpointVersionRepository midpointVersionRepository;
    private final AuthService authService;
    private final OpenProjectProperties openProjectProperties;
    private final CapabilityRepository capabilityRepository;

    public ApplicationMapper(RequestRepository requestRepository, VoteRepository voteRepository,
                             DownloadRepository downloadRepository, OwnershipService ownershipService,
                             MidpointVersionRepository midpointVersionRepository,
                             AuthService authService, OpenProjectProperties openProjectProperties,
                             CapabilityRepository capabilityRepository) {
        this.requestRepository = requestRepository;
        this.voteRepository = voteRepository;
        this.downloadRepository = downloadRepository;
        this.ownershipService = ownershipService;
        this.midpointVersionRepository = midpointVersionRepository;
        this.authService = authService;
        this.openProjectProperties = openProjectProperties;
        this.capabilityRepository = capabilityRepository;
    }

    // ── Tag helpers ───────────────────────────────────────────────────────────

    public List<ApplicationTagDto> filterTagsByType(Application app, ApplicationTag.ApplicationTagType tagType) {
        if (app.getApplicationApplicationTags() == null) return null;
        return app.getApplicationApplicationTags().stream()
                .filter(aat -> aat.getApplicationTag().getTagType() == tagType)
                .map(this::mapToApplicationTagDto)
                .toList();
    }

    public List<ApplicationTagDto> mapAllTags(Application app) {
        if (app.getApplicationApplicationTags() == null) return null;
        return app.getApplicationApplicationTags().stream()
                .map(this::mapToApplicationTagDto)
                .toList();
    }

    public ApplicationTagDto mapToApplicationTagDto(ApplicationApplicationTag appTag) {
        return new ApplicationTagDto(
                appTag.getApplicationTag().getId(),
                appTag.getApplicationTag().getName(),
                appTag.getApplicationTag().getDisplayName(),
                appTag.getApplicationTag().getTagType() != null
                        ? appTag.getApplicationTag().getTagType().name() : null
        );
    }

    // ── Integration-method versions ───────────────────────────────────────────

    /**
     * Maps the integration methods {@code viewer} may see to IntegrationMethodDto, telling them the
     * support ticket of every revision they are allowed to see one for. Capabilities are collected from
     * IntegrationMethodCapability → items → Capability.
     */
    public List<IntegrationMethodDto> mapIntegrationMethods(Application app, String viewer) {
        if (app.getIntegrationMethods() == null) return null;

        return mapIntegrationMethods(app.getIntegrationMethods().stream()
                .filter(method -> authService.canView(viewer, method))
                .toList(), viewer);
    }

    /**
     * Maps {@code methods} as given: the caller has already held back those {@code viewer} may not see.
     */
    public List<IntegrationMethodDto> mapIntegrationMethods(List<IntegrationMethod> methods, String viewer) {
        List<Capability> offered = capabilityRepository.findByOfferedForMethodTrueOrderByDisplayOrderAsc();
        List<Integer> allMidpointIds = allMidpointVersionIds();
        return methods.stream()
                .map(method -> {
                    List<String> capabilities = collectCapabilities(method);
                    String lifecycleState = method.getLifecycleState() != null
                            ? method.getLifecycleState().name() : null;

                    // Connector info from first linked connector
                    String connectorVersion = null;
                    Map<Integer, String> connectorVersionByMidpoint = Map.of();
                    List<Integer> supportedMidpointIds = supportedMidpointVersionIds(method, allMidpointIds);
                    String framework = null;
                    String connectorDisplayName = null;
                    String downloadLink = null;
                    String errorMessage = null;
                    LocalDate releasedDate = null;
                    if (!method.getConnectors().isEmpty()) {
                        IntegrationMethodConnector link = method.getConnectors().get(0);
                        if (link.getConnector() != null) {
                            connectorDisplayName = link.getConnector().getDisplayName();
                            ConnectorBundle bundle = link.getConnector().getConnectorBundle();
                            if (bundle != null) {
                                if (bundle.getFramework() != null) {
                                    framework = bundle.getFramework().name();
                                }
                            }
                            Optional<ConnectorVersion> used = ConnectorVersions.used(link);
                            connectorVersion = used.map(ConnectorVersions::versionOf).orElse(null);
                            connectorVersionByMidpoint = versionByMidpoint(link, supportedMidpointIds);
                            ConnectorBundleVersion usedCbv = used.map(ConnectorVersion::getConnectorBundleVersion)
                                    .orElse(null);
                            if (usedCbv != null) {
                                downloadLink = usedCbv.getBrowseLink();
                                errorMessage = usedCbv.getErrorMessage();
                                releasedDate = usedCbv.getCreatedAt() != null
                                        ? usedCbv.getCreatedAt().toLocalDate() : null;
                            }
                        }
                    }

                    // Every linked connector, so the card can list them all.
                    List<IncludedConnectorDto> includedConnectors = method.getConnectors().stream()
                            .filter(l -> l.getConnector() != null)
                            .map(l -> new IncludedConnectorDto(
                                    l.getConnector().getFullyQualifiedClassName(),
                                    l.getConnector().getDisplayName(),
                                    ConnectorVersions.used(l).map(ConnectorVersions::versionOf).orElse(null),
                                    l.getConnector().getDescription(),
                                    mapConnectorTags(l.getConnector()),
                                    versionByMidpoint(l, supportedMidpointIds)))
                            .toList();

                    List<String> integMethodTypes = method.getIntegMethodTypes().stream()
                            .map(IntegrationMethodType::getDisplayName)
                            .toList();

                    List<IntegrationMethodObjectCapabilitiesDto> objectClassCapabilities = method.getCapabilities().stream()
                            .map(cap -> mapObjectCapabilities(cap, offered))
                            .toList();

                    long downloadCount = method.getConnectors().stream()
                            .map(IntegrationMethodConnector::getConnector)
                            .filter(Objects::nonNull)
                            .flatMap(c -> c.getConnectorVersions().stream())
                            .map(ConnectorVersion::getConnectorBundleVersion)
                            .filter(Objects::nonNull)
                            .distinct()
                            .mapToLong(cbv -> cbv.getDownloads() != null ? cbv.getDownloads().size() : 0L)
                            .sum();

                    Integer supportTicketId = visibleSupportTicketId(method, viewer);
                    String supportTicketUrl = supportTicketId != null
                            ? openProjectProperties.workPackageUrl(supportTicketId) : null;

                    return new IntegrationMethodDto(
                            method.getId(),
                            method.getDescription(),
                            method.getLimitations(),
                            null,           // implementationTags
                            capabilities,
                            objectClassCapabilities,
                            connectorVersion,
                            null,           // systemVersion
                            releasedDate,   // connector_bundle_version.created_at
                            visibleAuthor(method, viewer),
                            lifecycleState,
                            downloadLink,
                            framework,
                            errorMessage,
                            downloadCount,
                            method.getMidpointMinVersionId(),
                            method.getMidpointMaxVersionId(),
                            method.getAppMinVersion(),
                            method.getAppMaxVersion(),
                            connectorDisplayName,
                            integMethodTypes,
                            method.getRevision(),
                            method.getDisplayName(),
                            method.getTutorial(),
                            method.getFilePath(),
                            method.getReviewedBy(),
                            ownershipService.toDto(method.getMaintainer()),
                            ownershipService.maintainerLabel(method),
                            method.getCreatedAt() != null ? method.getCreatedAt().toLocalDate() : null,
                            method.getUpdated() != null ? method.getUpdated().toLocalDate() : null,
                            includedConnectors,
                            supportTicketId,
                            supportTicketUrl,
                            method.supportTier(),
                            !method.linkedConnectors().isEmpty(),
                            supportedMidpointIds,
                            connectorVersionByMidpoint
                    );
                })
                .toList();
    }

    private List<Integer> allMidpointVersionIds() {
        return midpointVersionRepository.findAll().stream().map(MidpointVersion::getId).sorted().toList();
    }

    /**
     * The midPoint versions a method runs on, in release order: those in its own range for which every
     * linked connector has a version. A connector without any built version does not narrow it, as
     * there is nothing to tell which midPoint it works with. A range entered backwards is read the
     * right way round, as the catalog always has.
     */
    public static List<Integer> supportedMidpointVersionIds(IntegrationMethod method, List<Integer> allIds) {
        Integer min = method.getMidpointMinVersionId();
        Integer max = method.getMidpointMaxVersionId();
        if (min != null && max != null && min > max) {
            Integer swap = min;
            min = max;
            max = swap;
        }
        Integer lo = min;
        Integer hi = max;
        List<IntegrationMethodConnector> links = method.getConnectors() == null ? List.of()
                : method.getConnectors().stream()
                .filter(l -> l.getConnector() != null && ConnectorVersions.used(l).isPresent())
                .toList();
        return allIds.stream()
                .filter(id -> MidpointRanges.covers(lo, hi, id))
                .filter(id -> links.stream().allMatch(l -> ConnectorVersions.used(l, id).isPresent()))
                .toList();
    }

    /** The version of the link's connector the method uses on each of the midPoint versions. */
    private static Map<Integer, String> versionByMidpoint(IntegrationMethodConnector link, List<Integer> midpointIds) {
        Map<Integer, String> versions = new LinkedHashMap<>();
        for (Integer id : midpointIds) {
            ConnectorVersions.used(link, id).map(ConnectorVersions::versionOf).ifPresent(v -> versions.put(id, v));
        }
        return versions;
    }

    /**
     * The author's username for the author themself or a superuser, otherwise null: the author is
     * our internal record, not someone the public should take for the method's author.
     */
    private String visibleAuthor(IntegrationMethod method, String viewer) {
        String author = method.getAuthor() != null ? method.getAuthor().getUsername() : null;
        if (author == null || viewer == null || viewer.isBlank()) {
            return null;
        }
        return author.equals(viewer) || authService.isSuperuser(viewer) ? author : null;
    }

    /**
     * The revision's support ticket id if {@code viewer} may be told it, otherwise null.
     */
    private Integer visibleSupportTicketId(IntegrationMethod method, String viewer) {
        if (viewer == null || viewer.isBlank()
                || method.getSupportTicketId() == null
                || !openProjectProperties.isEnabled()) {
            return null;
        }
        // The organization ids are part of the check: an item maintained by an organization
        // carries no maintainer username, so a name-only comparison would hide the ticket
        // from the very org-mates the review concerns.
        return authService.canEdit(viewer, method.getLifecycleState(), method.getAuthor(), method.getMaintainer())
                ? method.getSupportTicketId() : null;
    }

    /**
     * Every capability offered to methods, in display order, with the object's state for it; one
     * without a row (offered only after the object was saved) is UNKNOWN.
     */
    private IntegrationMethodObjectCapabilitiesDto mapObjectCapabilities(IntegrationMethodCapability cap,
                                                                         List<Capability> offered) {
        Map<Integer, CapabilityState> stored = new HashMap<>();
        if (cap.getItems() != null) {
            cap.getItems().stream()
                    .filter(item -> item.getState() != null)
                    .forEach(item -> stored.put(item.getCapabilityId(), item.getState()));
        }
        List<IntegrationMethodCapabilityStateDto> states = offered.stream()
                .map(c -> new IntegrationMethodCapabilityStateDto(
                        c.getName(), stored.getOrDefault(c.getId(), CapabilityState.UNKNOWN)))
                .toList();
        return new IntegrationMethodObjectCapabilitiesDto(cap.getObjectClass(), states);
    }

    /** Supported capabilities only: the cards, the list filters and the application detail show nothing else. */
    private List<String> collectCapabilities(IntegrationMethod method) {
        if (method.getCapabilities() == null) return null;
        return method.getCapabilities().stream()
                .filter(cap -> cap.getItems() != null)
                .flatMap(cap -> cap.getItems().stream())
                .filter(item -> item.getState() == CapabilityState.YES)
                .filter(item -> item.getCapability() != null && item.getCapability().getName() != null)
                .map(item -> item.getCapability().getName())
                .distinct()
                .toList();
    }

    public List<String> extractFrameworks(Application app) {
        if (app.getIntegrationMethods() == null || app.getIntegrationMethods().isEmpty()) return null;
        return app.getIntegrationMethods().stream()
                .flatMap(m -> m.getConnectors().stream())
                .map(IntegrationMethodConnector::getConnector)
                .filter(c -> c != null && c.getConnectorBundle() != null
                        && c.getConnectorBundle().getFramework() != null)
                .map(c -> c.getConnectorBundle().getFramework().name())
                .distinct()
                .toList();
    }

    // ── ApplicationDto mapping ────────────────────────────────────────────────

    /**
     * The application as {@code viewer} may see it, which for the submitting side and the reviewer
     * includes the support ticket of each revision they are concerned with - see
     * {@link #mapIntegrationMethods(Application, String)}. Pass null for an anonymous read.
     */
    public ApplicationDto mapToApplicationDto(Application app, String viewer) {
        List<String> capabilities = null;
        List<ObjectClassCapabilityDto> objectClassCapabilities = null;
        String requester = null;
        Long requestId = null;
        Long voteCount = null;
        String integrationNeed = null;
        String requestedIntegrationMethodType = null;

        if (app.getLifecycleState() == Application.ApplicationLifecycleType.REQUESTED) {
            Optional<Request> requestOpt = requestRepository.findByApplicationId(app.getId());
            if (requestOpt.isPresent()) {
                Request request = requestOpt.get();
                objectClassCapabilities = request.getObjectClassCapabilities().stream()
                        .filter(occ -> occ.getCapabilities() != null && occ.getCapabilities().length > 0)
                        .map(occ -> new ObjectClassCapabilityDto(
                                occ.getObjectName(),
                                Arrays.stream(occ.getCapabilities()).map(Enum::name).toList(),
                                occ.isResourceWide()
                        ))
                        .toList();
                capabilities = objectClassCapabilities.stream()
                        .flatMap(occ -> occ.capabilities().stream())
                        .distinct()
                        .collect(java.util.stream.Collectors.toList());
                requester = request.getRequester();
                requestId = request.getId();
                voteCount = voteRepository.countByRequestId(requestId);
                integrationNeed = request.getIntegrationNeed();
                requestedIntegrationMethodType = request.getIntegrationMethodType() != null
                        ? request.getIntegrationMethodType().getDisplayName() : null;
            }
        }
        return mapToApplicationDto(app, capabilities, requester, requestId, voteCount,
                objectClassCapabilities, integrationNeed, requestedIntegrationMethodType, viewer);
    }

    public ApplicationDto mapToApplicationDto(Application app, List<String> capabilities, String requester,
                                               Long requestId, Long voteCount) {
        return mapToApplicationDto(app, capabilities, requester, requestId, voteCount, null, null, null, null);
    }

    public ApplicationDto mapToApplicationDto(Application app, List<String> capabilities, String requester,
                                               Long requestId, Long voteCount,
                                               List<ObjectClassCapabilityDto> objectClassCapabilities,
                                               String integrationNeed, String requestedIntegrationMethodType,
                                               String viewer) {
        List<CountryOfOriginDto> origins = mapOrigins(app);
        List<ApplicationTagDto> categories = filterTagsByType(app, ApplicationTag.ApplicationTagType.CATEGORY);
        List<ApplicationTagDto> tags = mapAllTags(app);
        List<IntegrationMethodDto> integrationMethods = mapIntegrationMethods(app, viewer);
        List<String> frameworks = extractFrameworks(app);
        String lifecycleState = app.getLifecycleState() != null ? app.getLifecycleState().name() : null;

        return ApplicationDto.builder()
                .id(app.getId())
                .displayName(app.getDisplayName())
                .description(app.getDescription())
                .logoPath(app.getLogoPath())
                .lifecycleState(lifecycleState)
                .updated(app.getUpdated())
                .createdAt(app.getCreatedAt())
                .capabilities(capabilities)
                .requester(requester)
                .origins(origins)
                .categories(categories)
                .tags(tags)
                .integrationMethods(integrationMethods)
                .requestId(requestId)
                .voteCount(voteCount)
                .integrationNeed(integrationNeed)
                .requestedIntegrationMethodType(requestedIntegrationMethodType)
                .frameworks(frameworks)
                .objectClassCapabilities(objectClassCapabilities)
                .build();
    }

    // ── ApplicationCardDto mapping ────────────────────────────────────────────

    public ApplicationCardDto toCardDto(Application app) {
        String lifecycleState = app.getLifecycleState() != null ? app.getLifecycleState().name() : null;
        List<CountryOfOriginDto> origins = mapOrigins(app);

        List<ApplicationTagDto> categories = null;
        List<ApplicationTagDto> tags = null;
        if (app.getApplicationApplicationTags() != null) {
            categories = app.getApplicationApplicationTags().stream()
                    .filter(aat -> aat.getApplicationTag().getTagType() == ApplicationTag.ApplicationTagType.CATEGORY)
                    .map(aat -> new ApplicationTagDto(aat.getApplicationTag().getId(),
                            aat.getApplicationTag().getName(), aat.getApplicationTag().getDisplayName(),
                            aat.getApplicationTag().getTagType().name()))
                    .toList();
            tags = app.getApplicationApplicationTags().stream()
                    .filter(aat -> aat.getApplicationTag().getTagType() != ApplicationTag.ApplicationTagType.CATEGORY)
                    .map(aat -> new ApplicationTagDto(aat.getApplicationTag().getId(),
                            aat.getApplicationTag().getName(), aat.getApplicationTag().getDisplayName(),
                            aat.getApplicationTag().getTagType().name()))
                    .toList();
        }

        Long requestId = null;
        Long voteCount = null;
        List<String> capabilities = new ArrayList<>();

        if (app.getLifecycleState() == Application.ApplicationLifecycleType.REQUESTED) {
            Optional<Request> requestOpt = requestRepository.findByApplicationId(app.getId());
            if (requestOpt.isPresent()) {
                Request request = requestOpt.get();
                requestId = request.getId();
                voteCount = voteRepository.countByRequestId(request.getId());
                request.getObjectClassCapabilities().stream()
                        .filter(occ -> occ.getCapabilities() != null)
                        .flatMap(occ -> Arrays.stream(occ.getCapabilities()))
                        .map(Enum::name)
                        .forEach(capabilities::add);
            }
        }

        // Collect capabilities from integration methods
        if (app.getIntegrationMethods() != null) {
            app.getIntegrationMethods().stream()
                    .flatMap(m -> collectCapabilities(m) != null ? collectCapabilities(m).stream() : Stream.empty())
                    .filter(cap -> !capabilities.contains(cap))
                    .forEach(capabilities::add);
        }

        List<String> frameworks = extractFrameworks(app);

        // The midPoint versions some ACTIVE method runs on, connectors included.
        List<String> midpointVersions = new ArrayList<>();
        // The first midPoint version each ACTIVE method runs on; when the user filters by a midPoint
        // version the app doesn't run on, the catalog shows "Available since" with the earliest of these.
        List<String> sinceMidpointVersions = null;
        if (app.getIntegrationMethods() != null) {
            List<Integer> allVersionIds = allMidpointVersionIds();
            Set<Integer> coveredIds = new TreeSet<>();
            Set<Integer> sinceIds = new TreeSet<>();
            for (IntegrationMethod method : app.getIntegrationMethods()) {
                if (LifecycleType.ACTIVE != method.getLifecycleState()) {
                    continue;
                }
                List<Integer> supported = supportedMidpointVersionIds(method, allVersionIds);
                coveredIds.addAll(supported);
                if (!supported.isEmpty()) {
                    sinceIds.add(supported.get(0));
                }
            }
            for (Integer id : coveredIds) {
                midpointVersions.add(String.valueOf(id));
            }
            sinceMidpointVersions = sinceIds.stream().map(String::valueOf).toList();
            if (sinceMidpointVersions.isEmpty()) {
                sinceMidpointVersions = null;
            }
        }

        // Distinct integration method type display names across the app's methods,
        // used by the catalog's "Integration method" filter.
        List<String> integrationMethodTypes = null;
        if (app.getIntegrationMethods() != null) {
            integrationMethodTypes = app.getIntegrationMethods().stream()
                    .filter(m -> LifecycleType.ACTIVE == m.getLifecycleState())
                    .filter(m -> m.getIntegMethodTypes() != null)
                    .flatMap(m -> m.getIntegMethodTypes().stream())
                    .map(IntegrationMethodType::getDisplayName)
                    .filter(name -> name != null)
                    .distinct()
                    .toList();
            if (integrationMethodTypes.isEmpty()) {
                integrationMethodTypes = null;
            }
        }

        // Distinct maintainer categories (Evolveum/Partner/Community) for the "Maintainer"
        // filter, taken from the category stamped on each integration method when it was
        // uploaded - it records the author's role at that moment.
        List<String> maintainers = null;
        if (app.getIntegrationMethods() != null) {
            maintainers = app.getIntegrationMethods().stream()
                    .map(IntegrationMethod::getMaintainer)
                    .map(maintainer -> maintainer.getCategory().getDisplayName())
                    .filter(StringUtils::isNotBlank)
                    .distinct()
                    .toList();
            if (maintainers.isEmpty()) {
                maintainers = null;
            }
        }

        return new ApplicationCardDto(
                app.getId(),
                app.getDisplayName(),
                app.getDescription(),
                app.getLogoPath(),
                lifecycleState,
                origins,
                categories,
                tags,
                capabilities.isEmpty() ? null : capabilities,
                requestId,
                voteCount,
                frameworks,
                midpointVersions.isEmpty() ? null : midpointVersions,
                sinceMidpointVersions,
                integrationMethodTypes,
                maintainers
        );
    }

    // ── IntegrationMethod list item ───────────────────────────────────────────

    public ImplementationListItemDto mapToIntegrationMethodListItemDto(IntegrationMethod method) {
        if (method == null) return null;
        IntegrationMethodConnector link = method.getConnectors().isEmpty()
                ? null
                : method.getConnectors().get(0);
        return buildIntegrationMethodListItem(method, link);
    }

    /**
     * Maps every connector linked to the given integration method to its own list item,
     * so a method revision with multiple connectors yields multiple entries.
     */
    public List<ImplementationListItemDto> mapConnectorsForMethod(IntegrationMethod method) {
        if (method == null) return List.of();
        return method.getConnectors().stream()
                .filter(link -> link.getConnector() != null)
                .map(link -> buildIntegrationMethodListItem(method, link))
                .toList();
    }

    private ImplementationListItemDto buildIntegrationMethodListItem(IntegrationMethod method, IntegrationMethodConnector link) {
        Connector connector = link != null ? link.getConnector() : null;
        String connectorMinVersion = link != null ? link.getConnectorMinVersion() : null;
        String connectorMaxVersion = link != null ? link.getConnectorMaxVersion() : null;
        Integer connectorId = null;
        String connectorVersion = null;
        String projectHomepage = null;
        String branchUrl = null;
        String gitCloneUrl = null;
        String buildFramework = null;
        String pathToProject = null;
        String className = null;
        Maintainer maintainer = null;
        String connectorDescription = null;
        String licenseType = null;
        String ticketingLink = null;
        String connectorDisplayName = null;
        String bundleDisplayName = null;
        String bundleName = null;
        String bundleFramework = null;
        String commitTag = null;
        String artifactUrl = null;
        boolean initialVersion = true;
        List<ObjectClassCapabilityDto> objectClassCapabilities = List.of();
        List<ConnectorTagDto> connectorTags = List.of();
        List<ConnectorVersionMidpointDto> versionMidpointRanges = List.of();

        if (connector != null) {
            connectorId = connector.getId();
            versionMidpointRanges = versionMidpointRanges(connector);
            className = connector.getFullyQualifiedClassName();
            maintainer = connector.getMaintainer();
            connectorDescription = connector.getDescription();
            connectorDisplayName = connector.getDisplayName();
            ConnectorBundle bundle = connector.getConnectorBundle();
            if (bundle != null) {
                // What describes the connector rather than one build of it lives on the bundle, and
                // that includes the two fields fixed after the first version (license, clone URL).
                licenseType = bundle.getLicense() != null ? bundle.getLicense().name() : null;
                ticketingLink = bundle.getTicketingLink();
                projectHomepage = bundle.getProjectHomepage();
                gitCloneUrl = bundle.getGitCloneUrl();
                bundleDisplayName = bundle.getDisplayName();
                bundleName = bundle.getBundleName();
                bundleFramework = bundle.getFramework() != null ? bundle.getFramework().name() : null;
                initialVersion = bundle.getBundleVersions().size() <= 1;
            }
            // The version this method uses: the newest one its link's max version admits.
            Optional<ConnectorVersion> latestCv = ConnectorVersions.used(link);
            if (latestCv.isPresent()) {
                ConnectorBundleVersion cbv = latestCv.get().getConnectorBundleVersion();
                connectorVersion = cbv.getBundleVersion() != null ? cbv.getBundleVersion() : cbv.getRevision();
                branchUrl = cbv.getBrowseLink();
                buildFramework = cbv.getBuildFramework() != null ? cbv.getBuildFramework().name() : null;
                pathToProject = cbv.getPathToProject();
                commitTag = cbv.getCommitTag();
                artifactUrl = cbv.getArtifactUrl();
                className = latestCv.get().getFullyQualifiedClassName() != null
                        ? latestCv.get().getFullyQualifiedClassName() : className;
            }
            objectClassCapabilities = mapConnectorVersionCapabilities(connector);
            connectorTags = mapConnectorTags(connector);
        }


        return new ImplementationListItemDto(
                method.getId(),
                connectorId,
                method.getDisplayName(),
                method.getDescription(),
                null,               // publishedDate (no direct field)
                connectorVersion,
                method.getDisplayName(),
                ownershipService.toDto(maintainer),
                ownershipService.maintainerLabel(maintainer),
                licenseType,
                connectorDescription,
                projectHomepage,
                branchUrl,
                ticketingLink,
                buildFramework,
                gitCloneUrl,
                pathToProject,
                className,
                connectorDisplayName,
                bundleDisplayName,
                bundleName,
                bundleFramework,
                commitTag,
                objectClassCapabilities,
                connectorMinVersion,
                connectorMaxVersion,
                initialVersion,
                connectorTags,
                artifactUrl,
                versionMidpointRanges
        );
    }

    /** Every built version of the connector, newest first, with the midPoint versions it works with. */
    public static List<ConnectorVersionMidpointDto> versionMidpointRanges(Connector connector) {
        Map<String, ConnectorVersionMidpointDto> byVersion = new LinkedHashMap<>();
        connector.getConnectorVersions().stream()
                .filter(cv -> cv.getConnectorBundleVersion() != null)
                .sorted(Comparator.comparing(ConnectorVersions::versionOf, ConnectorVersions::compare).reversed())
                .forEach(cv -> byVersion.putIfAbsent(ConnectorVersions.versionOf(cv), new ConnectorVersionMidpointDto(
                        ConnectorVersions.versionOf(cv), cv.getMidpointMinVersionId(), cv.getMidpointMaxVersionId())));
        return List.copyOf(byVersion.values());
    }

    public List<ConnectorTagDto> mapConnectorTags(Connector connector) {
        if (connector.getConnectorConnectorTags() == null) {
            return List.of();
        }
        return connector.getConnectorConnectorTags().stream()
                .map(ConnectorConnectorTag::getConnectorTag)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(ConnectorTag::getName))
                .map(tag -> new ConnectorTagDto(tag.getName(), tag.getDisplayName()))
                .toList();
    }

    /**
     * Collects the object-class capabilities of the connector's first connector version,
     * grouped by object class, so the edit form can pre-fill the capability picker.
     */
    private List<ObjectClassCapabilityDto> mapConnectorVersionCapabilities(Connector connector) {
        return connector.getConnectorVersions().stream()
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .map(this::mapCapabilitiesOf)
                .orElseGet(List::of);
    }

    /**
     * Collects the object-class capabilities of the connector's latest published
     * (ACTIVE) connector version, grouped by object class, so the publish form can pre-fill
     * the capability picker. Versions still in review (IN_REVIEW) are ignored.
     */
    public List<ObjectClassCapabilityDto> mapLatestPublishedConnectorVersionCapabilities(Connector connector) {
        return connector.getConnectorVersions().stream()
                .filter(cv -> cv.getLifecycleState() == LifecycleType.ACTIVE)
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .map(this::mapCapabilitiesOf)
                .orElseGet(List::of);
    }

    /**
     * The version a user knows the connector by, read off the same row as the capabilities above:
     * the bundle version, as the revision is only a record counter.
     */
    public String latestPublishedConnectorVersion(Connector connector) {
        return connector.getConnectorVersions().stream()
                .filter(cv -> cv.getLifecycleState() == LifecycleType.ACTIVE)
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .map(cv -> {
                    ConnectorBundleVersion cbv = cv.getConnectorBundleVersion();
                    return cbv != null && cbv.getBundleVersion() != null ? cbv.getBundleVersion() : cv.getRevision();
                })
                .orElse(connector.getRevision());
    }

    private List<ObjectClassCapabilityDto> mapCapabilitiesOf(ConnectorVersion cv) {
        return cv.getCapabilities().stream()
                .filter(cap -> cap.getItems() != null && !cap.getItems().isEmpty())
                .map(cap -> new ObjectClassCapabilityDto(
                        cap.getObjectClass(),
                        cap.getItems().stream()
                                .filter(item -> item.getCapability() != null
                                        && item.getCapability().getName() != null)
                                .map(item -> item.getCapability().getName())
                                .toList(),
                        cap.isResourceWide()
                ))
                .toList();
    }

    // ── Shared helpers ────────────────────────────────────────────────────────

    private List<CountryOfOriginDto> mapOrigins(Application app) {
        if (app.getApplicationOrigins() == null) return null;
        return app.getApplicationOrigins().stream()
                .map(ao -> new CountryOfOriginDto(
                        ao.getCountryOfOrigin().getId(),
                        ao.getCountryOfOrigin().getName(),
                        ao.getCountryOfOrigin().getDisplayName()))
                .toList();
    }
}
