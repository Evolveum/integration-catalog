/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.common.ItemFile;
import com.evolveum.midpoint.integration.catalog.configuration.GithubProperties;
import com.evolveum.midpoint.integration.catalog.configuration.JenkinsProperties;
import com.evolveum.midpoint.integration.catalog.configuration.TraceHeaders;
import com.evolveum.midpoint.integration.catalog.dto.AddConnectorDto;
import com.evolveum.midpoint.integration.catalog.dto.ApplicationTagDto;
import com.evolveum.midpoint.integration.catalog.dto.ConnectorVersionMidpointDto;
import com.evolveum.midpoint.integration.catalog.dto.EditConnectorDto;
import com.evolveum.midpoint.integration.catalog.dto.EditIntegrationMethodDto;
import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodCapabilityGroupDto;
import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodObjectCapabilitiesDto;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerDto;
import com.evolveum.midpoint.integration.catalog.dto.UploadConnectorDto;
import com.evolveum.midpoint.integration.catalog.dto.UploadIntegrationDto;
import com.evolveum.midpoint.integration.catalog.dto.UploadIntegrationMethodDto;
import com.evolveum.midpoint.integration.catalog.integration.GithubClient;
import com.evolveum.midpoint.integration.catalog.integration.JenkinsClient;
import com.evolveum.midpoint.integration.catalog.object.*;
import com.evolveum.midpoint.integration.catalog.repository.*;
import com.evolveum.midpoint.integration.catalog.object.ConnVersionCapability;
import com.evolveum.midpoint.integration.catalog.object.ConnVersionCapabilityItem;
import com.evolveum.midpoint.integration.catalog.object.IntegrationMethodType;

import com.evolveum.midpoint.integration.catalog.service.event.ConnectorAddedToReviewEvent;
import com.evolveum.midpoint.integration.catalog.service.event.IntegrationMethodCancelledEvent;
import com.evolveum.midpoint.integration.catalog.service.event.IntegrationMethodSubmittedEvent;
import com.evolveum.midpoint.integration.catalog.util.ConnectorVersions;
import com.evolveum.midpoint.integration.catalog.util.MidpointRanges;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.HttpException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConnectorUploadService {

    public static final String DEFAULT_REVISION = "1.0";

    /**
     * The states a row is in while it awaits approval. A superuser may edit a revision that is already
     * REVIEWING, and the rows that adds are IN_REVIEW, so publishing has to promote both or they would
     * stay out of the catalog under a published method.
     */
    static final Set<LifecycleType> UNDER_REVIEW =
            Set.of(LifecycleType.IN_REVIEW, LifecycleType.REVIEWING);
    private final ApplicationRepository applicationRepository;
    private final IntegrationMethodRepository integrationMethodRepository;
    private final ConnectorRepository connectorRepository;
    private final ConnectorVersionRepository connectorVersionRepository;
    private final ConnectorBundleRepository connectorBundleRepository;
    private final ConnectorBundleVersionRepository connectorBundleVersionRepository;
    private final DownloadRepository downloadRepository;
    private final GithubProperties githubProperties;
    private final JenkinsProperties jenkinsProperties;
    private final ApplicationTagService applicationTagService;
    private final CapabilityRepository capabilityRepository;
    private final IntegrationMethodCapabilityRepository integrationMethodCapabilityRepository;
    private final IntegrationMethodCapabilityItemRepository integrationMethodCapabilityItemRepository;
    private final ConnVersionCapabilityRepository connVersionCapabilityRepository;
    private final ConnVersionCapabilityItemRepository connVersionCapabilityItemRepository;
    private final IntegrationMethodTypeRepository integrationMethodTypeRepository;
    private final IntegrationMethodConnectorRepository integrationMethodConnectorRepository;
    private final TutorialStorageService tutorialStorageService;
    private final OwnershipService ownershipService;
    private final ApplicationEventPublisher events;
    private final TraceHeaders traceHeaders;
    private final MidpointVersionRepository midpointVersionRepository;

    private record ApplicationResolution(
            Application application,
            boolean isNew,
            List<String> originNames,
            List<ApplicationTagDto> tagDtos) {
    }

    /**
     * @param isNewConnector whether {@link #connector()} is a connector already published in the
     *                       catalog, linked as it is. Nothing about it is created or changed, so the
     *                       publish skips everything that exists to get a new connector built and
     *                       reviewed.
     */
    private record UploadResolution(
            IntegrationMethod integrationMethod,
            Connector connector,
            ConnectorBundle bundle,
            boolean isNewConnector) {
    }

    @Transactional
    public String uploadIntegration(UploadIntegrationDto dto, String username) {
        ApplicationResolution appRes = resolveApplication(dto);
        UploadResolution uploadRes = resolveUpload(dto, appRes.application(), username);

        MaintainerDto methodMaintainer = dto.integrationMethod().maintainer() != null
                ? dto.integrationMethod().maintainer()
                : dto.connector().maintainer();
        ownershipService.stampNew(uploadRes.integrationMethod(), username, methodMaintainer);

        applicationTagService.processOrigins(appRes.application(), appRes.originNames(), appRes.isNew());
        applicationTagService.processTags(appRes.application(), appRes.tagDtos(), appRes.isNew());

        // The version a link's range starts at when the form leaves it blank: what the connector is at.
        String connectorVersionKey;
        if (uploadRes.isNewConnector()) {
            ConnectorBundleVersion bundleVersion = createBundleVersion(
                    dto.connector(), uploadRes.bundle(), username);
            bundleVersion.setConnectorBundle(uploadRes.bundle());

            ConnectorVersion connectorVersion = createConnectorVersion(
                    dto.connector(), uploadRes.connector(), bundleVersion, username);
            connectorVersion.setConnector(uploadRes.connector());
            // The wizard asks for the method's range only; the connector's first version starts with it.
            takeMidpointRangeOf(uploadRes.integrationMethod(), connectorVersion);
            connectorVersionKey = versionKeyOf(connectorVersion);

            uploadRes.bundle().getConnectors().add(uploadRes.connector());

            //don't support for now
//            createGitHubRepositoryIfNeeded(uploadRes, bundleVersion, connectorVersion, dto.files());

            persistEntities(uploadRes, bundleVersion, connectorVersion);
            saveConnectorVersionCapabilities(dto, connectorVersion);
        } else {
            requireMidpointOverlap(uploadRes.integrationMethod().getMidpointMinVersionId(),
                    uploadRes.integrationMethod().getMidpointMaxVersionId(), uploadRes.connector());
            connectorVersionKey = currentVersionOf(uploadRes.connector());
        }

        IntegrationMethodConnector imc = new IntegrationMethodConnector();
        imc.setConnector(uploadRes.connector());
        // connector_minversion is NOT NULL: same fallback as addConnector when the request leaves it blank.
        imc.setConnectorMinVersion(firstNonBlank(
                dto.connector().connectorMinVersion(), connectorVersionKey, DEFAULT_REVISION));
        imc.setConnectorMaxVersion(emptyToNull(dto.connector().connectorMaxVersion()));
        imc.setIntegrationMethod(uploadRes.integrationMethod());
        uploadRes.integrationMethod().getConnectors().add(imc);

        persistEntities(appRes, uploadRes);
        saveIntegrationMethodCapabilities(dto, uploadRes.integrationMethod());

        // The revision is now in front of a reviewer; open its support work package once this commits.
        events.publishEvent(new IntegrationMethodSubmittedEvent(
                uploadRes.integrationMethod().getId(), uploadRes.integrationMethod().getRevision(),
                SubmissionFlow.CREATE, null));

        return appRes.application().getId() + "|" + uploadRes.integrationMethod().getId();
    }

    private ApplicationResolution resolveApplication(UploadIntegrationDto dto) {
        Application application = dto.application();
        boolean isNew = (application.getId() == null);
        List<String> originNames = application.getOrigins();
        List<ApplicationTagDto> tagDtos = application.getTags();

        if (application.getId() != null) {
            application = applicationRepository.findById(application.getId())
                    .orElseThrow(() -> new RuntimeException("Application not found"));
        } else {
            if (application.getName() == null || application.getName().isEmpty()) {
                String generatedName = application.getDisplayName()
                        .toLowerCase()
                        .replaceAll("\\s+", "_")
                        .replaceAll("[^a-z0-9_]", "")
                        .replaceAll("_+", "_")
                        .replaceAll("^_|_$", "");
                application.setName(generatedName);
            }

            application.setLifecycleState(Application.ApplicationLifecycleType.IN_REVIEW);
        }
        return new ApplicationResolution(application, isNew, originNames, tagDtos);
    }

    private UploadResolution resolveUpload(UploadIntegrationDto dto, Application application, String username) {
        UploadIntegrationMethodDto imDto = dto.integrationMethod();
        UploadConnectorDto connDto = dto.connector();
        boolean isNewConnector = true;

        IntegrationMethod integrationMethod;
        Connector connector;
        ConnectorBundle bundle;

        integrationMethod = new IntegrationMethod();
        integrationMethod.setApplication(application);
        integrationMethod.setLifecycleState(LifecycleType.IN_REVIEW);
        MidpointRanges.requireOrdered(imDto.midpointMinVersion(), imDto.midpointMaxVersion());
        integrationMethod.setMidpointMinVersionId(imDto.midpointMinVersion());
        integrationMethod.setMidpointMaxVersionId(imDto.midpointMaxVersion());
        setApplicationVersionRange(integrationMethod, imDto.appMinVersion(), imDto.appMaxVersion());

        if (imDto.displayName() != null) {
            integrationMethod.setDisplayName(imDto.displayName());
        }
        if (imDto.revision() != null) {
            integrationMethod.setRevision(imDto.revision());
        }
        if (imDto.description() != null) {
            integrationMethod.setDescription(imDto.description());
        }
        if (imDto.limitations() != null) {
            integrationMethod.setLimitations(imDto.limitations());
        }
        if (imDto.tutorial() != null) {
            integrationMethod.setTutorial(imDto.tutorial());
        }
        if (imDto.typeIds() != null && !imDto.typeIds().isEmpty()) {
            List<IntegrationMethodType> types = integrationMethodTypeRepository.findAllById(imDto.typeIds());
            integrationMethod.setIntegMethodTypes(types);
        }

        if (connDto.existingConnectorId() != null) {
            // The author picked a connector already published in the catalog.
            connector = connectorRepository.findById(connDto.existingConnectorId())
                    .orElseThrow(() -> new RuntimeException(
                            "Connector not found: " + connDto.existingConnectorId()));
            bundle = connector.getConnectorBundle();
            isNewConnector = false;
        } else {
            // Entirely new integration method with a new connector bundle

            bundle = createConnectorBundle(connDto, username);
            connector = new Connector();
            connector.setDisplayName(connDto.displayName());
            connector.setRevision(DEFAULT_REVISION);
            ownershipService.stampNew(connector, username, connDto.maintainer());
            connector.setDescription(connDto.description());
            connector.setFullyQualifiedClassName(connDto.className());
            connector.setConnectorBundle(bundle);
        }

        // Safety net for bundles that predate the generated placeholder (or were reused from an older
        // row): bundle_name must never be empty, since it is the key the build callback matches on.
        if (bundle.getBundleName() == null || bundle.getBundleName().isBlank()) {
            bundle.setBundleName(newBundleNamePlaceholder());
        }

        return new UploadResolution(integrationMethod, connector, bundle, isNewConnector);
    }

    private ConnectorBundle createConnectorBundle(UploadConnectorDto dto, String username) {
        ConnectorBundle.FrameworkType framework = dto.framework();
        if (framework == null && dto.buildFramework() != null) {
            framework = (dto.buildFramework() == BuildFrameworkType.MAVEN)
                    ? ConnectorBundle.FrameworkType.JAVA_BASED
                    : ConnectorBundle.FrameworkType.LOW_CODE;
        }
        if (framework == null) {
            throw new IllegalArgumentException("Framework must be specified");
        }

        ConnectorBundle bundle = new ConnectorBundle();
        bundle.setRevision(DEFAULT_REVISION);
        bundle.setFramework(framework);
        bundle.setBuildFramework(dto.buildFramework());
        bundle.setLicense(dto.license() != null ? dto.license() : ConnectorBundle.LicenseType.EUPL);
        // bundle_name is the bundle's technical identity and never comes from the form. It starts as a
        // generated placeholder so the column is never empty, and the Jenkins build callback replaces it
        // with the real Maven bundle name once a build reports one (BuildCallbackService#successBuild).
        bundle.setBundleName(newBundleNamePlaceholder());
        // The form's "Connector bundle name" is the bundle's label, so it lands in display_name - and
        // it is the only thing that does. An author who leaves it empty leaves the bundle unnamed;
        // borrowing the connector's name instead would show them a bundle name they never gave.
        bundle.setDisplayName(emptyToNull(dto.bundleDisplayName()));
        ownershipService.stampNew(bundle, username, dto.maintainer());
        bundle.setTicketingLink(dto.ticketingSystemLink());
        bundle.setProjectHomepage(dto.projectHomepage());
        bundle.setGitCloneUrl(dto.gitCloneUrl());
        // description, path_to_project and build_framework are deliberately not set: the first belongs
        // to the connector, the other two to the bundle version that is built from them.
        bundle.setLifecycleState(LifecycleType.IN_REVIEW);
        return bundle;
    }

    private static void takeMidpointRangeOf(IntegrationMethod method, ConnectorVersion cv) {
        cv.setMidpointMinVersionId(method.getMidpointMinVersionId());
        cv.setMidpointMaxVersionId(method.getMidpointMaxVersionId());
    }

    /**
     * A new connector added to a method in the edit form supports the current midPoint version on (falling
     * back to the method's start while no version is marked current), up to {@code max}; the range has to
     * share a midPoint version with the method's.
     */
    private void setNewConnectorMidpointRange(IntegrationMethod method, ConnectorVersion cv, Integer max) {
        Integer min = midpointVersionRepository.findFirstByIsCurrentTrue()
                .map(MidpointVersion::getId)
                .orElse(method.getMidpointMinVersionId());
        MidpointRanges.requireOrdered(min, max);
        if (!MidpointRanges.overlap(method.getMidpointMinVersionId(), method.getMidpointMaxVersionId(), min, max)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The new connector supports only midPoint "
                    + "versions this integration method does not.");
        }
        cv.setMidpointMinVersionId(min);
        cv.setMidpointMaxVersionId(max);
    }

    /**
     * A connector is linked to a method only when one of its versions works with at least one midPoint
     * version the method supports; otherwise the method could never be set up with it.
     */
    private static void requireMidpointOverlap(Integer methodMin, Integer methodMax, Connector connector) {
        boolean overlaps = connector.getConnectorVersions() != null && connector.getConnectorVersions().stream()
                .filter(cv -> cv.getConnectorBundleVersion() != null)
                .anyMatch(cv -> MidpointRanges.overlap(methodMin, methodMax,
                        cv.getMidpointMinVersionId(), cv.getMidpointMaxVersionId()));
        if (!overlaps) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No version of the connector "
                    + connector.getDisplayName() + " works with the midPoint versions this integration method supports.");
        }
    }

    /** Saves the range as given; it is free text, checked neither against the application's versions nor for order. */
    private static void setApplicationVersionRange(IntegrationMethod method, String min, String max) {
        method.setAppMinVersion(min == null || min.isBlank() ? null : min.trim());
        method.setAppMaxVersion(max == null || max.isBlank() ? null : max.trim());
    }

    private ConnectorBundleVersion createBundleVersion(UploadConnectorDto dto, ConnectorBundle bundle, String username) {
        String version = dto.version() != null ? dto.version() : DEFAULT_REVISION;

        if (bundle.getId() != null) {
            Optional<ConnectorBundleVersion> existing = connectorBundleVersionRepository
                    .findByConnectorBundleIdAndBundleVersion(bundle.getId(), version);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        ConnectorBundleVersion cbv = new ConnectorBundleVersion();
        cbv.setRevision(DEFAULT_REVISION);
        ownershipService.stampNew(cbv, username, dto.maintainer());
        cbv.setBundleVersion(version);
        cbv.setConnectorBundle(bundle);
        cbv.setBuildFramework(dto.buildFramework());
        cbv.setPathToProject(dto.pathToProject());
        cbv.setBrowseLink(dto.projectHomepage());
        cbv.setGitCloneUrl(dto.gitCloneUrl());
        cbv.setCommitTag(dto.commitTag());
        cbv.setLifecycleState(LifecycleType.IN_REVIEW);
        return cbv;
    }

    private ConnectorVersion createConnectorVersion(UploadConnectorDto dto, Connector connector,
                                                    ConnectorBundleVersion bundleVersion, String username) {
        ConnectorVersion cv = new ConnectorVersion();
        cv.setConnector(connector);
        cv.setConnectorBundleVersion(bundleVersion);
        cv.setRevision(DEFAULT_REVISION);
        ownershipService.stampNew(cv, username, dto.maintainer());
        cv.setFullyQualifiedClassName(dto.className());
        cv.setLifecycleState(LifecycleType.IN_REVIEW);
        return cv;
    }

    /**
     * A fresh placeholder for {@code connector_bundle.bundle_name}: a UUID string, so a bundle always has
     * a unique technical identity even before a build has told us its real Maven bundle name. Never
     * derived from user input — the form's bundle name field is a label and goes to {@code display_name}.
     */
    private String newBundleNamePlaceholder() {
        return UUID.randomUUID().toString();
    }

    private void createGitHubRepositoryIfNeeded(UploadResolution res, ConnectorBundleVersion bundleVersion,
                                                ConnectorVersion connectorVersion, List<ItemFile> files) {
        if (ConnectorBundle.FrameworkType.LOW_CODE.equals(res.bundle().getFramework())) {
            boolean hasLinks = (bundleVersion.getBrowseLink() != null && !bundleVersion.getBrowseLink().isEmpty())
                    || (bundleVersion.getGitCloneUrl() != null && !bundleVersion.getGitCloneUrl().isEmpty());
            if (!hasLinks) {
                try {
                    GithubClient githubClient = new GithubClient(githubProperties);
                    GHRepository repo = githubClient.createProjectForConnectorVersion(
                            res.integrationMethod().getDisplayName(), connectorVersion, files);
                    String browseLink = repo.getHtmlUrl().toString() + "/tree/main";
                    bundleVersion.setGitCloneUrl(repo.getHttpTransportUrl());
                    bundleVersion.setBrowseLink(browseLink);
                    res.bundle().setProjectHomepage(browseLink);
                } catch (Exception e) {
                    String msg = (e instanceof HttpException httpEx && httpEx.getResponseCode() == 401)
                            ? "Unable to create GitHub repository - bad credentials."
                            : "Unable to create GitHub repository: " + e.getMessage();
                    log.error(msg);
                    bundleVersion.setErrorMessage(msg);
                }
            }
        }
    }

    /**
     * Starts the build of one connector bundle version - one artifact, one build. Parameters come
     * from the bundle version, not the bundle, which would supply an older version's inputs.
     */
    public String triggerJenkinsPipeline(ConnectorBundleVersion cbv, IntegrationMethod method) {
        try {
            ConnectorBundle bundle = cbv.getConnectorBundle();
            List<ConnectorVersion> versions = cbv.getConnectorVersions();
            String commitHash = blankIfNull(cbv.getCommitTag());
            // The bundle is the source of truth for the clone URL; the version keeps a copy of it.
            String gitCloneUrl = blankIfNull(bundle != null && bundle.getGitCloneUrl() != null
                    ? bundle.getGitCloneUrl() : cbv.getGitCloneUrl());
            String framework = blankIfNull(bundle != null && bundle.getFramework() != null
                    ? bundle.getFramework().name() : null);
            String buildFramework = blankIfNull(cbv.getBuildFramework() != null
                    ? cbv.getBuildFramework().name() : null);
            String pathToProject = blankIfNull(cbv.getPathToProject());
            String classNames = versions.stream()
                    .map(ConnectorVersion::getFullyQualifiedClassName)
                    .filter(name -> name != null && !name.isBlank())
                    .distinct()
                    .collect(Collectors.joining(","));
            ConnectorVersion newest = versions.stream()
                    .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                    .orElse(null);

            JenkinsClient jenkinsClient = new JenkinsClient(jenkinsProperties, traceHeaders);
            HttpResponse<String> response = jenkinsClient.triggerJob(
                    Map.ofEntries(
                            Map.entry("REPOSITORY_URL", gitCloneUrl),
                            Map.entry("COMMIT_HASH", commitHash),
                            Map.entry("INTEGRATION_METHOD_UUID", method.getId().toString()),
                            Map.entry("INTEGRATION_METHOD_REVISION", method.getRevision()),
                            Map.entry("INTEGRATION_METHOD_TITLE", method.getDisplayName() != null ? method.getDisplayName() : ""),
                            Map.entry("CONNECTOR_BUNDLE_VERSION_ID", String.valueOf(cbv.getId())),
                            Map.entry("CONNECTOR_BUNDLE_VERSION_REVISION", blankIfNull(cbv.getRevision())),
                            Map.entry("CONNECTOR_VERSION_ID", newest != null ? String.valueOf(newest.getId()) : ""),
                            Map.entry("CONNECTOR_VERSION_REVISION", newest != null ? blankIfNull(newest.getRevision()) : ""),
                            Map.entry("BUNDLE_FRAMEWORK", framework),
                            Map.entry("BUILD_FRAMEWORK", buildFramework),
                            Map.entry("SKIP_DEPLOY", "false"),
                            Map.entry("CONNECTOR_CLASS", classNames),
                            Map.entry("PATH_TO_PROJECT", pathToProject)));
            log.info("Jenkins job triggered for bundle version {}/{} with {} connector class(es) (HTTP {})",
                    cbv.getId(), cbv.getRevision(), versions.size(), response.statusCode());
            return response.body();
        } catch (Exception e) {
            log.error("Failed to trigger Jenkins pipeline: {}", e.getMessage());
            return e.getMessage();
        }
    }

    @Transactional
    public String editIntegrationMethod(UUID methodId, String currentRevision, EditIntegrationMethodDto dto) {
        IntegrationMethod existing = integrationMethodRepository.findById(new IntegrationMethodId(methodId, currentRevision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + currentRevision));

        // A rejected revision is resubmitted in place (like an in-review draft), not forked into a new
        // instance
        boolean editingDraft = existing.getLifecycleState() == LifecycleType.IN_REVIEW
                || existing.getLifecycleState() == LifecycleType.REJECTED
                || existing.getLifecycleState() == LifecycleType.REVIEWING;

        if (dto.minorBump() && editingDraft) {
            // "Save" on an in-review/rejected draft: a small correction. Bump in place (2.1 -> 2.2),
            // replacing the draft row so a draft keeps a single record while it is being revised.
            String minorEdit = rewriteWithMinorBump(existing, methodId, currentRevision, dto);

            events.publishEvent(new IntegrationMethodSubmittedEvent(methodId, minorEdit,
                    SubmissionFlow.EDIT, currentRevision));
            return minorEdit;
        }

        // Otherwise spawn a fresh in-review draft, leaving the edited revision intact:
        //   - "Save" on a published revision -> minor draft (2.0 -> 2.1); on publish it replaces 2.0;
        //   - "Save as new version"          -> a brand-new major version. The number is the next
        //     available major across ALL of this method's revisions, not simply currentMajor + 1 -
        //     so "Save as new version" from 1.0 while 2.0 already exists creates 3.0, not a 2.0 clash.
        String newRevision = dto.minorBump()
                ? bumpMinorRevision(currentRevision)
                : nextMajorRevision(methodId, existing.getApplication().getId());
        IntegrationMethod clash = integrationMethodRepository
                .findById(new IntegrationMethodId(methodId, newRevision))
                .orElse(null);
        if (clash != null) {
            // A minor "Save" from a published revision whose target minor draft already exists
            // (e.g. 1.0 -> 1.1 while a 1.1 review draft is present) overwrites that in-review draft
            // with the latest edit instead of failing. A published/active clash is still refused.
            if (dto.minorBump() && clash.getLifecycleState() == LifecycleType.IN_REVIEW) {
                deleteDraft(clash, methodId);
            } else {
                throw new IllegalStateException("Revision " + newRevision + " already exists for this method; "
                        + "edit that draft instead of creating another.");
            }
        }
        createDraft(existing, dto, newRevision);
        return newRevision;
    }

    /**
     * Creates a fresh in-review draft revision of a method, copying metadata, connectors and tutorial
     * files forward and leaving the source revision intact. Used both by "Save" on a published revision
     * (minor bump) and by "Save as new version" (major bump).
     */
    private IntegrationMethod createDraft(IntegrationMethod existing, EditIntegrationMethodDto dto, String newRevision) {
        IntegrationMethod updated = createNewRevisionOfIntegrationMethod(
                existing, newRevision, dto, false);

        integrationMethodRepository.save(updated);

        if (dto != null) {
            saveIntegrationMethodCapabilities(dto.capabilities(), updated);
        } else {
            copyCapabilities(existing, updated);
        }

        // A draft forked off another revision is a submission in its own right
        events.publishEvent(new IntegrationMethodSubmittedEvent(updated.getId(), newRevision,
                dto != null && dto.minorBump() ? SubmissionFlow.EDIT : SubmissionFlow.UPGRADE, existing.getRevision()));

        return updated;
    }

    /**
     * Removes an in-review draft revision and its tutorial folder so its revision number can be
     * reused. Capabilities and connector links cascade away with the entity. The flush makes the
     * delete visible before the replacement draft is saved under the same (methodId, revision) key.
     */
    private void deleteDraft(IntegrationMethod draft, UUID methodId) {
        tutorialStorageService.deleteTutorialFolder(methodId, draft.getRevision());
        integrationMethodRepository.delete(draft);
        integrationMethodRepository.flush();
    }

    /**
     * Rewrites a revision in place with a minor bump (1.1 -> 1.2), deleting the superseded record so
     * only one survives. A rejected revision flips back to IN_REVIEW, as does anything it links.
     */
    private String rewriteWithMinorBump(IntegrationMethod existing, UUID methodId,
                                        String currentRevision, EditIntegrationMethodDto dto) {
        String newRevision = bumpMinorRevision(currentRevision);
        // Resubmitting a rejected revision flips it back to IN_REVIEW; an in-review draft stays as-is.
        boolean wasRejected = existing.getLifecycleState() == LifecycleType.REJECTED;

        IntegrationMethod updated = createNewRevisionOfIntegrationMethod(existing, newRevision, dto, true);
        if (!wasRejected) {
            updated.setLifecycleState(existing.getLifecycleState());
            // Keep the reviewer on a revision edited during its review (REVIEWING survives the rewrite);
            // a resubmitted rejected revision starts a fresh review cycle with no reviewer.
            updated.setReviewedBy(existing.getReviewedBy());
        }

        integrationMethodRepository.save(updated);
        saveIntegrationMethodCapabilities(dto.capabilities(), updated);

        // A resubmitted rejected revision had its connectors marked REJECTED; put them back to
        // IN_REVIEW so they are re-reviewed with this revision (and can be re-activated on approval).
        if (wasRejected) {
            resetRejectedConnectorsToInReview(updated);
        }

        // Drop the superseded revision; its capabilities and connector links cascade away.
        integrationMethodRepository.delete(existing);
        integrationMethodRepository.flush();

        return newRevision;
    }

    private IntegrationMethod createNewRevisionOfIntegrationMethod(
            IntegrationMethod existing, String newRevision, EditIntegrationMethodDto dto, boolean rewriteExisting) {

        IntegrationMethod updated = new IntegrationMethod();
        updated.setId(existing.getId());
        updated.setRevision(newRevision);
        updated.setApplication(existing.getApplication());
        updated.setCreatedAt(existing.getCreatedAt());
        updated.setLifecycleState(LifecycleType.IN_REVIEW);
        ownershipService.copyOwnership(existing, updated);
        if (dto != null && dto.maintainer() != null) {
            ownershipService.assignMaintainer(updated, dto.maintainer());
        }
        if (rewriteExisting) {
            updated.setSupportTicketId(existing.getSupportTicketId());
        }
        String tutorialFolder;
        if (rewriteExisting) {
            // Move the single tutorial folder over to the bumped revision and point file_path at it.
            tutorialFolder = tutorialStorageService.renameTutorialFolder(existing.getId(), existing.getRevision(), newRevision);
        } else {
            // Carry tutorial files forward into the new revision's own folder, then point file_path at it.
            tutorialFolder = tutorialStorageService.copyTutorialFolder(existing.getId(), existing.getRevision(), newRevision);
        }
        updated.setFilePath(tutorialFolder);
        // The types the edit chose, or the ones the source revision had when it did not say. A list of
        // the new revision's own either way: two revisions may not share one collection instance.
        updated.setIntegMethodTypes(dto != null && dto.typeIds() != null
                ? new ArrayList<>(integrationMethodTypeRepository.findAllById(dto.typeIds()))
                : new ArrayList<>(existing.getIntegMethodTypes()));
        if (dto != null) {
            MidpointRanges.requireOrdered(dto.midpointMinVersion(), dto.midpointMaxVersion());
            updated.setMidpointMinVersionId(dto.midpointMinVersion());
            updated.setMidpointMaxVersionId(dto.midpointMaxVersion());
            setApplicationVersionRange(updated, dto.appMinVersion(), dto.appMaxVersion());
            updated.setDisplayName(dto.displayName());
            updated.setDescription(dto.description());
            updated.setLimitations(dto.limitations());
            updated.setTutorial(dto.tutorial());
        } else {
            updated.setMidpointMinVersionId(existing.getMidpointMinVersionId());
            updated.setMidpointMaxVersionId(existing.getMidpointMaxVersionId());
            updated.setAppMinVersion(existing.getAppMinVersion());
            updated.setAppMaxVersion(existing.getAppMaxVersion());
            updated.setDisplayName(existing.getDisplayName());
            updated.setDescription(existing.getDescription());
            updated.setLimitations(existing.getLimitations());
            updated.setTutorial(existing.getTutorial());
        }

        copyConnectorLinks(existing, updated);

        return updated;
    }

    private void copyConnectorLinks(IntegrationMethod from, IntegrationMethod to) {
        for (IntegrationMethodConnector oldLink : from.getConnectors()) {
            IntegrationMethodConnector newLink = new IntegrationMethodConnector();
            newLink.setIntegrationMethod(to);
            newLink.setConnector(oldLink.getConnector());
            newLink.setConnectorMinVersion(oldLink.getConnectorMinVersion());
            newLink.setConnectorMaxVersion(oldLink.getConnectorMaxVersion());
            to.getConnectors().add(newLink);
        }
    }

    /**
     * Starts a review on an in-review revision: flips IN_REVIEW -> REVIEWING, which locks it for its
     * author so no changes land under the reviewer, and opens the approve/reject actions.
     */
    @Transactional
    public void startReviewIntegrationMethod(UUID methodId, String revision, String username) {
        IntegrationMethod draft = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));
        if (draft.getLifecycleState() != LifecycleType.IN_REVIEW) {
            throw new IllegalStateException("Only in-review revisions can be put under review: " + methodId + "/" + revision);
        }
        setConditionallyLifecycleState(draft, Set.of(LifecycleType.IN_REVIEW), LifecycleType.REVIEWING);
        draft.setReviewedBy(username);
        log.info("Started review of integration method {}/{}", methodId, revision);
    }

    private void setConditionallyLifecycleState(IntegrationMethod draft, Set<LifecycleType> inStates, LifecycleType newState) {
        draft.setLifecycleState(newState);
        draft.getConnectors()
                .forEach(imc -> {
                    Connector connector = imc.getConnector();
                    setConditionallyLifecycleState(connector, inStates, newState);
                });
    }

    /**
     * Moves the rows beneath a connector out of the given lifecycle states, leaving every row in any
     * other state alone - so a published connector reused by the revision keeps its ACTIVE rows
     * through the review it takes no part in.
     */
    private void setConditionallyLifecycleState(Connector connector, Set<LifecycleType> inStates,
                                                LifecycleType newState) {
        ConnectorBundle bundle = connector.getConnectorBundle();
        if (bundle != null) {
            if (inStates.contains(bundle.getLifecycleState())) {
                bundle.setLifecycleState(newState);
            }
            bundle.getBundleVersions().stream()
                    .filter(bv -> inStates.contains(bv.getLifecycleState()))
                    .forEach(bv -> bv.setLifecycleState(newState));
        }
        connector.getConnectorVersions().stream()
                .filter(cv -> inStates.contains(cv.getLifecycleState()))
                .forEach(cv -> cv.setLifecycleState(newState));
    }

    /**
     * Stops an ongoing review: flips REVIEWING -> IN_REVIEW and clears the reviewer, so the
     * revision is editable again and a review can later be restarted from scratch.
     */
    @Transactional
    public void stopReviewIntegrationMethod(UUID methodId, String revision, String username) {
        IntegrationMethod draft = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));
        if (draft.getLifecycleState() != LifecycleType.REVIEWING) {
            throw new IllegalStateException("Only revisions under review can have the review stopped: " + methodId + "/" + revision);
        }
        setConditionallyLifecycleState(draft, Set.of(LifecycleType.REVIEWING), LifecycleType.IN_REVIEW);
        draft.setReviewedBy(null);
        log.info("Stopped review of integration method {}/{}", methodId, revision);
    }

    /**
     * Publishes (approves) an in-review revision: activates it and deletes any other ACTIVE revision
     * sharing its major version, so 2.1 supersedes 2.0 while 3.0 leaves 2.x standing.
     */
    @Transactional
    public void approveIntegrationMethod(UUID methodId, String revision, String username) {
        IntegrationMethod draft = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));
        if (draft.getLifecycleState() != LifecycleType.REVIEWING) {
            throw new IllegalStateException("Only reviewing revisions can be approved: " + methodId + "/" + revision);
        }

        int major = parseMajor(revision);
        UUID applicationId = draft.getApplication().getId();
        // All revisions of this method live under the same application; filter that set down to the
        // method's own revisions (the method id is stable across revisions).
        List<IntegrationMethod> superseded = integrationMethodRepository.findByApplicationId(applicationId).stream()
                .filter(m -> m.getId().equals(methodId))
                .filter(m -> !m.getRevision().equals(revision))
                .filter(m -> m.getLifecycleState() == LifecycleType.ACTIVE)
                .filter(m -> parseMajor(m.getRevision()) == major)
                .toList();

        for (IntegrationMethod old : superseded) {
            tutorialStorageService.deleteTutorialFolder(methodId, old.getRevision());
            integrationMethodRepository.delete(old);
        }
        if (!superseded.isEmpty()) {
            integrationMethodRepository.flush();
        }

        draft.setLifecycleState(LifecycleType.ACTIVE);
        draft.setReviewedBy(username);

        // Publishing the method also makes its connectors catalog-visible
        promoteConnectorsToActive(draft);

        Application application = draft.getApplication();
        if (application.getLifecycleState() != Application.ApplicationLifecycleType.ACTIVE) {
            application.setLifecycleState(Application.ApplicationLifecycleType.ACTIVE);
            applicationRepository.save(application);
            log.info("Promoted application {} to ACTIVE after publishing method {}/{}",
                    application.getId(), methodId, revision);
        }

        log.info("Published integration method {}/{}; superseded {} active revision(s) of major {}",
                methodId, revision, superseded.size(), major);
    }

    /**
     * Activates everything beneath every connector linked to a method revision, so a published
     * method's connectors become visible. Only draft records are promoted: REVIEWING, and IN_REVIEW
     * for a connector added while the review was already running.
     */
    private void promoteConnectorsToActive(IntegrationMethod method) {
        // A link always has a connector: connector_id is NOT NULL, and deleting a connector cascades
        // the link away rather than blanking it.
        for (IntegrationMethodConnector link : method.getConnectors()) {
            Connector connector = reload(link.getConnector());

            // A copy-on-write clone is folded back into the connector it came from here, so an
            // approved correction shows on EVERY method linking that connector, and a new version joins
            // the connector it belongs to. Only a clone that changed the connector identity stays a
            // separate connector and is promoted below.
            connector = mergeCloneIntoOriginal(method, link, connector);
            connector = reload(connector);

            setConditionallyLifecycleState(connector, UNDER_REVIEW, LifecycleType.ACTIVE);
        }
    }

    /**
     * Mark the connectors introduced with a rejected method revision as REJECTED — the mirror of
     * promoteConnectorsToActive. Only draft records (newly introduced with this revision) are
     * rejected; existing ACTIVE catalog connectors reused by the method are left untouched.
     */
    private void rejectConnectorsOfMethod(IntegrationMethod method) {
        for (IntegrationMethodConnector link : method.getConnectors()) {
            Connector connector = link.getConnector();
            if (connector == null) {
                continue;
            }

            setConditionallyLifecycleState(connector, UNDER_REVIEW, LifecycleType.REJECTED);
        }
    }

    /**
     * Undo a rejection on the connectors of a method: flip REJECTED records back to IN_REVIEW.
     * ACTIVE connectors the method merely reuses are left untouched.
     */
    private void resetRejectedConnectorsToInReview(IntegrationMethod method) {
        for (IntegrationMethodConnector link : method.getConnectors()) {
            Connector connector = link.getConnector();
            if (connector == null) {
                continue;
            }

            setConditionallyLifecycleState(connector, Set.of(LifecycleType.REJECTED), LifecycleType.IN_REVIEW);
        }
    }

    /**
     * Reject an in-review integration method revision: mark it REJECTED and record the reviewer.
     * The revision is kept (not deleted) so the rejection and its author remain auditable.
     */
    @Transactional
    public void rejectIntegrationMethod(UUID methodId, String revision, String username) {
        IntegrationMethod draft = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));
        if (draft.getLifecycleState() != LifecycleType.REVIEWING) {
            throw new IllegalStateException("Only in-review revisions can be rejected: " + methodId + "/" + revision);
        }

        draft.setLifecycleState(LifecycleType.REJECTED);
        draft.setReviewedBy(username);
        // Reject the connectors introduced with this revision too (mirrors promoteConnectorsToActive).
        rejectConnectorsOfMethod(draft);
        log.info("Rejected integration method {}/{}", methodId, revision);
    }

    /**
     * Withdraws an in-review revision: deletes it, the connectors it introduced, and the application
     * too when that revision was all a never-published application had, so no app is left stuck in
     * review with nothing to review.
     */
    @Transactional
    public boolean cancelIntegrationMethod(UUID methodId, String revision, String username) {
        IntegrationMethod draft = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));
        if (draft.getLifecycleState() != LifecycleType.IN_REVIEW) {
            throw new IllegalStateException("Only in-review revisions can be cancelled: " + methodId + "/" + revision);
        }

        Integer workPackageId = draft.getSupportTicketId();
        Application application = draft.getApplication();
        boolean deleteApplication = deleteUnpublishedRevision(draft);

        if (workPackageId != null) {
            events.publishEvent(new IntegrationMethodCancelledEvent(methodId, revision, workPackageId, username));
        }
        log.info("Cancelled integration method {}/{}{}", methodId, revision,
                deleteApplication ? "; deleted its application " + application.getId() : "");
        return deleteApplication;
    }

    /**
     * Deletes a revision that has been REJECTED since before {@code rejectedBefore}, as cancelling
     * does. Its work package is left alone: the review there is already over.
     */
    @Transactional
    public boolean purgeRejectedIntegrationMethod(UUID methodId, String revision, LocalDateTime rejectedBefore) {
        Optional<IntegrationMethod> found = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision));
        if (found.isEmpty() || found.get().getLifecycleState() != LifecycleType.REJECTED
                || !found.get().getUpdated().isBefore(rejectedBefore)) {
            return false;
        }
        Application application = found.get().getApplication();
        boolean deleteApplication = deleteUnpublishedRevision(found.get());
        log.info("Purged integration method {}/{} rejected since {}{}", methodId, revision,
                found.get().getUpdated(), deleteApplication ? "; deleted its application " + application.getId() : "");
        return true;
    }

    /**
     * Deletes a never-approved revision with its tutorial, the connectors it introduced, and the
     * application too when that revision was all a never-published application had, so no app is
     * left stuck in review with nothing to review.
     */
    private boolean deleteUnpublishedRevision(IntegrationMethod draft) {
        UUID methodId = draft.getId();
        String revision = draft.getRevision();
        Application application = draft.getApplication();
        List<Connector> linkedConnectors = draft.getConnectors().stream()
                .map(IntegrationMethodConnector::getConnector)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        application.getIntegrationMethods().remove(draft);
        tutorialStorageService.deleteTutorialFolder(methodId, revision);
        integrationMethodRepository.delete(draft);
        integrationMethodRepository.flush();

        deleteConnectorsIntroducedBy(linkedConnectors);

        // Only an app the publish flow created is removed; a REQUESTED app keeps its request and votes.
        boolean deleteApplication = application.getLifecycleState() == Application.ApplicationLifecycleType.IN_REVIEW
                && integrationMethodRepository.findByApplicationId(application.getId()).isEmpty();
        if (deleteApplication) {
            applicationRepository.delete(application);
        }
        return deleteApplication;
    }

    /**
     * Deletes the connectors a revision brought in and has just let go of (cancelled, or the connector
     * removed from it) - new ones and copy-on-write clones - i.e. those no revision links any more and
     * that never had a version published. A connector reused from the catalog is left alone.
     *
     * <p>Every such connector starts in a bundle of its own, deleted with it. Only a build can have
     * merged it into a published bundle, which then stays and loses just what the revision brought.
     */
    private void deleteConnectorsIntroducedBy(List<Connector> connectors) {
        List<Connector> introduced = connectors.stream()
                .filter(c -> integrationMethodConnectorRepository.findByConnector_Id(c.getId()).isEmpty())
                .filter(c -> c.getConnectorVersions().stream()
                        .noneMatch(cv -> cv.getLifecycleState() == LifecycleType.ACTIVE))
                .toList();

        Map<Integer, ConnectorBundle> bundles = new LinkedHashMap<>();
        for (Connector connector : introduced) {
            ConnectorBundle bundle = connector.getConnectorBundle();
            if (bundle == null) {
                connectorRepository.delete(connector);
            } else {
                bundles.putIfAbsent(bundle.getId(), bundle);
            }
        }

        for (ConnectorBundle bundle : bundles.values()) {
            List<Connector> leaving = bundle.getConnectors().stream().filter(introduced::contains).toList();
            if (bundle.getLifecycleState() != LifecycleType.ACTIVE && leaving.size() == bundle.getConnectors().size()) {
                connectorBundleRepository.delete(bundle);
                continue;
            }
            // Both parents hold the connector versions with orphanRemoval, so they leave through the
            // collections; deleting them directly would be undone by the cascade from the bundle.
            Set<ConnectorBundleVersion> touched = new HashSet<>();
            for (Connector connector : leaving) {
                for (ConnectorVersion cv : connector.getConnectorVersions()) {
                    ConnectorBundleVersion cbv = cv.getConnectorBundleVersion();
                    if (cbv != null) {
                        cbv.getConnectorVersions().remove(cv);
                        touched.add(cbv);
                    }
                }
                bundle.getConnectors().remove(connector);
            }
            bundle.getBundleVersions().removeIf(cbv -> touched.contains(cbv)
                    && cbv.getLifecycleState() != LifecycleType.ACTIVE
                    && cbv.getConnectorVersions().isEmpty());
        }
        connectorRepository.flush();
        log.info("Deleted {} unlinked, never-published connector(s)", introduced.size());
    }

    /**
     * Stores every capability offered to methods on each object, with the state sent for it; one
     * the request leaves out is stored as UNKNOWN.
     */
    private void saveIntegrationMethodCapabilities(List<IntegrationMethodObjectCapabilitiesDto> groups,
                                                   IntegrationMethod target) {
        if (groups == null) {
            return;
        }
        List<Capability> offered = capabilityRepository.findByOfferedForMethodTrueOrderByDisplayOrderAsc();
        for (IntegrationMethodObjectCapabilitiesDto group : groups) {
            if (group.objectClass() == null || group.objectClass().isBlank()) {
                continue;
            }
            IntegrationMethodCapability cap = new IntegrationMethodCapability();
            cap.setObjectClass(group.objectClass());
            cap.setIntegrationMethod(target);
            cap = integrationMethodCapabilityRepository.save(cap);
            Map<String, CapabilityState> sent = new HashMap<>();
            if (group.capabilities() != null) {
                group.capabilities().stream()
                        .filter(c -> c.name() != null && c.state() != null)
                        .forEach(c -> sent.put(c.name(), c.state()));
            }
            for (Capability capability : offered) {
                IntegrationMethodCapabilityItem item = new IntegrationMethodCapabilityItem();
                item.setIntegrationMethodCapabilityId(cap.getId());
                item.setCapabilityId(capability.getId());
                item.setState(sent.getOrDefault(capability.getName(), CapabilityState.UNKNOWN));
                integrationMethodCapabilityItemRepository.save(item);
            }
        }
    }

    @Transactional
    public String addConnectorToIntegrationMethod(UUID methodId, String revision,
                                                  AddConnectorDto dto, String username) {
        IntegrationMethod source = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));

        // Checked before forking, which would otherwise copy tutorial files for nothing.
        if (dto.existingConnectorId() != null
                && source.getConnectors().stream()
                .anyMatch(link -> link.getConnector() != null
                        && dto.existingConnectorId().equals(link.getConnector().getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The connector is already linked to this integration method.");
        }
        if (dto.existingConnectorId() != null) {
            connectorRepository.findById(dto.existingConnectorId()).ifPresent(existing -> requireMidpointOverlap(
                    dto.midpointMinVersion() != null ? dto.midpointMinVersion() : source.getMidpointMinVersionId(),
                    dto.midpointMaxVersion() != null ? dto.midpointMaxVersion() : source.getMidpointMaxVersionId(),
                    existing));
        }

        boolean forkedNewDraft = source.getLifecycleState() == LifecycleType.ACTIVE;
        IntegrationMethod target;
        if (forkedNewDraft) {
            target = createDraft(source, null, nextMajorRevision(source.getId(), source.getApplication().getId()));
        } else {
            target = source;
        }

        // Before the connector: whether it is new or existing, it is checked against this range.
        if (dto.midpointMinVersion() != null) {
            target.setMidpointMinVersionId(dto.midpointMinVersion());
        }
        if (dto.midpointMaxVersion() != null) {
            target.setMidpointMaxVersionId(dto.midpointMaxVersion());
        }

        Connector connector;
        String connectorMinVersion;

        if (dto.existingConnectorId() != null) {
            connector = connectorRepository.findById(dto.existingConnectorId())
                    .orElseThrow(() -> new RuntimeException("Connector not found: " + dto.existingConnectorId()));
            connectorMinVersion = firstNonBlank(dto.connectorVersionFrom(), currentVersionOf(connector), DEFAULT_REVISION);
        } else {
            UploadConnectorDto connDto = new UploadConnectorDto(
                    dto.displayName(),
                    dto.framework(),
                    dto.version(),
                    dto.license(),
                    dto.buildFramework(),
                    dto.description(),
                    dto.maintainer(),
                    dto.projectHomepage(),
                    null,
                    dto.gitCloneUrl(),
                    dto.className(),
                    dto.pathToProject(),
                    dto.commitTag(),
                    dto.bundleDisplayName(),
                    null,
                    dto.connectorVersionFrom(),
                    dto.connectorVersionTo());

            ConnectorBundle bundle = createConnectorBundle(connDto, username);
            connectorBundleRepository.save(bundle);

            ConnectorBundleVersion bundleVersion = createBundleVersion(connDto, bundle, username);
            connectorBundleVersionRepository.save(bundleVersion);

            connector = new Connector();
            connector.setDisplayName(dto.displayName());
            connector.setRevision(DEFAULT_REVISION);
            ownershipService.stampNew(connector, username, dto.maintainer());
            connector.setDescription(dto.description());
            connector.setFullyQualifiedClassName(dto.className());
            connector.setConnectorBundle(bundle);
            connectorRepository.save(connector);

            ConnectorVersion connectorVersion = createConnectorVersion(connDto, connector, bundleVersion, username);
            setNewConnectorMidpointRange(target, connectorVersion, dto.connectorMidpointMaxVersion());
            connectorVersionRepository.save(connectorVersion);

            connectorMinVersion = firstNonBlank(dto.connectorVersionFrom(), versionKeyOf(connectorVersion), DEFAULT_REVISION);
            saveConnectorVersionCapabilities(dto.connectorCapabilities(), connectorVersion);
        }

        IntegrationMethodConnector imc = new IntegrationMethodConnector();
        imc.setConnector(connector);
        imc.setConnectorMinVersion(connectorMinVersion);
        imc.setConnectorMaxVersion(emptyToNull(dto.connectorVersionTo()));
        imc.setIntegrationMethod(target);
        target.getConnectors().add(imc);

        integrationMethodRepository.save(target);

        if (!forkedNewDraft) {
            events.publishEvent(new ConnectorAddedToReviewEvent(methodId, target.getRevision(), connector.getId()));
        }
        return target.getRevision();
    }

    /** Deep-copies a method's object-class capabilities (and their capability items) onto another revision. */
    private void copyCapabilities(IntegrationMethod from, IntegrationMethod to) {
        for (IntegrationMethodCapability oldCap : from.getCapabilities()) {
            IntegrationMethodCapability newCap = new IntegrationMethodCapability();
            newCap.setObjectClass(oldCap.getObjectClass());
            newCap.setIntegrationMethod(to);
            IntegrationMethodCapability saved = integrationMethodCapabilityRepository.save(newCap);
            for (IntegrationMethodCapabilityItem oldItem : oldCap.getItems()) {
                IntegrationMethodCapabilityItem item = new IntegrationMethodCapabilityItem();
                item.setIntegrationMethodCapabilityId(saved.getId());
                item.setCapabilityId(oldItem.getCapabilityId());
                item.setState(oldItem.getState());
                integrationMethodCapabilityItemRepository.save(item);
            }
        }
    }

    /**
     * Removes a connector from an integration method revision. The link always goes (orphanRemoval on
     * the method's connectors collection deletes the join row); the connector goes too when nothing
     * links it any more and it was never published, the same rule a cancelled revision applies -
     * otherwise it would be left behind with no method to reach it from.
     */
    @Transactional
    public void deleteConnectorFromIntegrationMethod(UUID methodId, String revision, Integer connectorId) {
        IntegrationMethod method = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));

        IntegrationMethodConnector link = method.getConnectors().stream()
                .filter(l -> l.getConnector() != null && connectorId.equals(l.getConnector().getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException(
                        "Connector " + connectorId + " is not linked to integration method " + methodId + "/" + revision));

        Connector connector = link.getConnector();
        method.getConnectors().remove(link);
        integrationMethodRepository.save(method);
        integrationMethodRepository.flush();

        deleteConnectorsIntroducedBy(List.of(connector));
    }

    /**
     * Updates the connector version range (min/max) that a given integration-method revision supports,
     * as set via the "Set up connector compatibility" modal. Only the link between the method and the
     * connector is touched; the connector itself is left unchanged.
     */
    @Transactional
    public void updateConnectorCompatibility(UUID methodId, String revision, Integer connectorId,
                                             String connectorVersionFrom, String connectorVersionTo) {
        IntegrationMethod method = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));

        IntegrationMethodConnector link = method.getConnectors().stream()
                .filter(l -> l.getConnector() != null && connectorId.equals(l.getConnector().getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException(
                        "Connector " + connectorId + " is not linked to integration method " + methodId + "/" + revision));

        String from = connectorVersionFrom == null || connectorVersionFrom.isBlank()
                ? firstNonBlank(currentVersionOf(link.getConnector()), DEFAULT_REVISION)
                : connectorVersionFrom.trim();
        String to = connectorVersionTo == null || connectorVersionTo.isBlank() ? null : connectorVersionTo.trim();

        link.setConnectorMinVersion(from);
        link.setConnectorMaxVersion(to);
        integrationMethodRepository.save(method);
    }

    /**
     * Deep-copies a connector and everything beneath it into new rows, for copy-on-write when one
     * revision edits a connector shared with another: the edit lands on the copy and leaves the
     * original untouched. The clone takes a fresh bundle revision to keep that key unique.
     *
     * <p>The older versions are copied too because the clone is a candidate replacement for the
     * connector, not a new version of it: on approval of a version bump
     * {@link #absorbOriginalIntoClone} moves every other method's link onto the clone and deletes
     * the original, and a clone that stays a separate connector is never backfilled at all. Only
     * the metadata-fold path discards them again, which is where the copying is wasted work.
     */
    private Connector cloneConnectorWithRelatedObjects(Connector src) {
        ConnectorBundle srcBundle = src.getConnectorBundle();
        ConnectorBundle bundle = ConnectorBundle.createConnectorBundleDraft(srcBundle);
        connectorBundleRepository.save(bundle);

        Connector connectorClone = Connector.createConnectorDraft(src);
        // The clone belongs to the bundle cloned with it, and points back at what it was cloned from:
        // approval finds the original through cloned_from, and folds a same-version edit back into it.
        // Always the first original, so a clone of a clone still folds back into it on approve.
        connectorClone.setConnectorBundle(bundle);
        connectorClone.setClonedFrom(src.getClonedFrom() != null ? src.getClonedFrom() : src.getId());
        connectorRepository.save(connectorClone);

        for (ConnectorVersion srcCv : src.getConnectorVersions()) {
            ConnectorBundleVersion srcCbv = srcCv.getConnectorBundleVersion();
            ConnectorBundleVersion cbv = null;
            // connector_bundle_version_id is nullable: a version row can exist before a build gave it
            // one, which is why newestVersionOf() screens for it too.
            if (srcCbv != null) {
                cbv = ConnectorBundleVersion.createConnectorBundleVersionDraft(srcCbv, bundle);
                connectorBundleVersionRepository.save(cbv);
                // Kept in sync in memory: a version change later in this transaction drops a copied
                // draft, and dropDraftVersion removes its emptied row through these collections.
                bundle.getBundleVersions().add(cbv);
            }

            ConnectorVersion cv = ConnectorVersion.createConnectorVersionDraft(srcCv, connectorClone, cbv);
            connectorVersionRepository.save(cv);
            if (cbv != null) {
                cbv.getConnectorVersions().add(cv);
            }

            cloneCapabilitiesOfConnectorVersion(srcCv, cv);

            connectorClone.getConnectorVersions().add(cv);
        }
        return connectorClone;
    }

    private void cloneCapabilitiesOfConnectorVersion(ConnectorVersion fromCv, ConnectorVersion toCv) {
        for (ConnVersionCapability srcCap : fromCv.getCapabilities()) {
            ConnVersionCapability cap = ConnVersionCapability.createConnVersionCapabilityDraft(srcCap, toCv);
            ConnVersionCapability savedCap = connVersionCapabilityRepository.save(cap);
            for (ConnVersionCapabilityItem srcItem : srcCap.getItems()) {
                ConnVersionCapabilityItem item =
                        ConnVersionCapabilityItem.createConnVersionCapabilityItemDraft(srcItem, savedCap);
                savedCap.getItems().add(item);
            }
            toCv.getCapabilities().add(savedCap);
        }
    }

    /**
     * Applies an "Edit connector" modal save. The connector version is NEVER changed automatically —
     * it has to match the Maven artifact, and catching duplicates is the reviewer's job.
     */
    @Transactional
    public void updateConnector(UUID methodId, String revision, Integer connectorId, EditConnectorDto dto,
                                String username) {
        applyConnectorEdit(methodId, revision, connectorId, dto, username);
        events.publishEvent(new IntegrationMethodSubmittedEvent(methodId, revision, SubmissionFlow.EDIT, null));
    }

    /**
     * The edit itself, in three steps: take the edit private if the connector is shared, write the
     * metadata onto it, then either correct the version row in place or add a new one.
     *
     * <p>That guarantee is the caller's, not this method's: nothing below checks that the revision is
     * unpublished, and {@code canEdit} admits an ACTIVE one. Calling the endpoint directly, without
     * the save that forks the revision, edits a published connector in place.
     */
    private void applyConnectorEdit(UUID methodId, String revision, Integer connectorId, EditConnectorDto dto,
                                    String username) {
        IntegrationMethod method = integrationMethodRepository.findById(new IntegrationMethodId(methodId, revision))
                .orElseThrow(() -> new RuntimeException("Integration method not found: " + methodId + "/" + revision));

        IntegrationMethodConnector link = method.getConnectors().stream()
                .filter(l -> l.getConnector() != null && connectorId.equals(l.getConnector().getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException(
                        "Connector " + connectorId + " is not linked to integration method " + methodId + "/" + revision));

        Connector connector = link.getConnector();

        assertFixedFieldsUnchanged(connector.getConnectorBundle(), dto);

        // This condition is needed for published connectors that user wants to edit.
        // After edit is done to connector, this will secure that other linked IM to this connector dont see the wanted change.
        // Only case when count == 1 is, when we add new connector (record does now exist in DB) to unpublished IM.
        if (integrationMethodConnectorRepository.countByConnector_Id(connectorId) > 1) {
            connector = cloneConnectorWithRelatedObjects(connector);
            link.setConnector(connector);
            integrationMethodRepository.save(method);
        }

        ConnectorBundle bundle = connector.getConnectorBundle();

        ConnectorVersion baseCv = baseVersionOf(connector, dto.baseVersion());
        ConnectorBundleVersion baseCbv = baseCv != null ? baseCv.getConnectorBundleVersion() : null;

        String currentVersion = firstNonBlank(
                baseCbv != null ? baseCbv.getBundleVersion() : null,
                baseCv != null ? baseCv.getRevision() : null,
                connector.getRevision(), DEFAULT_REVISION);
        // The version is whatever the editor typed; the connector's own revision is only the fallback
        // for a connector with no version row yet. Editing metadata therefore never invents a version -
        // a row is added only for a version string no row carries - and a version that collides with an
        // existing row is stamped with a duplicate error for the reviewer rather than merged silently.
        String requestedVersion = (dto.version() != null && !dto.version().isBlank())
                ? dto.version().trim() : currentVersion;

        boolean versionChanged = !requestedVersion.equals(currentVersion);
        Map<String, ConnectorVersionMidpointDto> midpointRanges = midpointRangesByVersion(dto);
        if (versionChanged && !midpointRanges.containsKey(requestedVersion)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Enter the midPoint versions the connector version " + requestedVersion + " supports.");
        }
        String currentClassName = firstNonBlank(baseCv != null ? baseCv.getFullyQualifiedClassName() : null,
                connector.getFullyQualifiedClassName());
        String requestedClassName = firstNonBlank(dto.className(), currentClassName);
        String requestedCommitTag = firstNonBlank(dto.commitTag(),
                baseCbv != null ? baseCbv.getCommitTag() : null);
        boolean classNameChanged = identifierDiffers(dto.className(), currentClassName);
        boolean buildChanged = classNameChanged
                || identifierDiffers(dto.commitTag(), baseCbv != null ? baseCbv.getCommitTag() : null);
        // A draft version that was never built only stands for the build to come, so a version change
        // replaces it rather than standing beside it - and a replacement duplicates nothing.
        boolean replacesUnbuiltDraft = versionChanged && isUnbuiltDraft(baseCv);

        connector.setDisplayName(dto.displayName());
        ownershipService.assignMaintainer(connector, dto.maintainer());
        connector.setDescription(dto.description());
        connector.setFullyQualifiedClassName(requestedClassName);
        connector.setRevision(requestedVersion);

        if (bundle != null) {
            bundle.setDisplayName(emptyToNull(dto.bundleDisplayName()));
            ownershipService.assignMaintainer(bundle, dto.maintainer());
            bundle.setTicketingLink(dto.supportPortal());
            bundle.setProjectHomepage(dto.projectHomepage());
            if (isInitialVersion(bundle)) {
                if (dto.license() != null) {
                    bundle.setLicense(dto.license());
                }
                if (dto.gitCloneUrl() != null && !dto.gitCloneUrl().isBlank()) {
                    bundle.setGitCloneUrl(dto.gitCloneUrl().trim());
                }
            }
            connectorBundleRepository.save(bundle);
        }

        if (!versionChanged && !classNameChanged) {
            if (baseCv != null) {
                applyVersionEdit(baseCv, baseCbv, dto, requestedClassName, requestedCommitTag, null);
            }
            applyMidpointRanges(connector, midpointRanges);
            requireMidpointOverlap(method.getMidpointMinVersionId(), method.getMidpointMaxVersionId(), connector);
            connectorRepository.save(connector);
            return;
        }

        // A version was asked for that the edited row does not carry: reuse the row already holding it
        // if there is one, otherwise add a row below. Rows are matched by version string, which is the
        // only identity they have outside this service.
        ConnectorVersion target = connector.getConnectorVersions().stream()
                .filter(v -> v.getConnectorBundleVersion() != null)
                .filter(v -> requestedVersion.equals(firstNonBlank(
                        v.getConnectorBundleVersion().getBundleVersion(), v.getRevision())))
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .orElse(null);

        if (target != null) {
            String errorMessage = versionChanged
                    ? "Duplicate version with (" + connector.getDisplayName() + " " + requestedVersion + ")"
                    : null;
            applyVersionEdit(target, target.getConnectorBundleVersion(), dto,
                    requestedClassName, requestedCommitTag, errorMessage);
        } else {
            String errorMessage = !buildChanged && !replacesUnbuiltDraft
                    ? "Duplicate version with (" + connector.getDisplayName() + " " + currentVersion + ")"
                    : null;

            ConnectorBundleVersion cbv = bundle == null || bundle.getId() == null ? null
                    : connectorBundleVersionRepository
                    .findByConnectorBundleIdAndBundleVersion(bundle.getId(), requestedVersion)
                    .orElse(null);
            if (cbv == null) {
                cbv = new ConnectorBundleVersion();
                cbv.setRevision(requestedVersion);
                cbv.setBundleVersion(requestedVersion);
                cbv.setConnectorBundle(bundle);
                ownershipService.stampNew(cbv, username, dto.maintainer());
                cbv.setLifecycleState(LifecycleType.IN_REVIEW);
                cbv.setBrowseLink(dto.projectHomepage());  // one link, not two - see createBundleVersion
                cbv.setPathToProject(emptyToNull(dto.pathToProject()));
                cbv.setCommitTag(requestedCommitTag);
                cbv.setBuildFramework(dto.buildFramework() != null ? dto.buildFramework()
                        : (baseCbv != null ? baseCbv.getBuildFramework() : null));
                cbv.setGitCloneUrl(bundle != null ? bundle.getGitCloneUrl()
                        : (baseCbv != null ? baseCbv.getGitCloneUrl() : null));
                connectorBundleVersionRepository.save(cbv);
            }

            ConnectorVersion cv = new ConnectorVersion();
            cv.setConnector(connector);
            cv.setConnectorBundleVersion(cbv);
            cv.setRevision(requestedVersion);
            ownershipService.stampNew(cv, username, dto.maintainer());
            cv.setFullyQualifiedClassName(requestedClassName);
            cv.setLifecycleState(LifecycleType.IN_REVIEW);
            cv.setErrorMessage(errorMessage);
            // A class name fix without a new version keeps the range of the row it was made on; a new
            // version gets the one the editor entered, below.
            if (baseCv != null) {
                cv.setMidpointMinVersionId(baseCv.getMidpointMinVersionId());
                cv.setMidpointMaxVersionId(baseCv.getMidpointMaxVersionId());
            }
            connectorVersionRepository.save(cv);
            connector.getConnectorVersions().add(cv);

            saveConnectorVersionCapabilities(dto.connectorCapabilities(), cv);
        }

        // Kept, the replaced draft would ask for a build of its own beside the new version.
        if (replacesUnbuiltDraft && baseCv != target) {
            dropDraftVersion(connector, baseCv);
        }

        if (versionChanged) {
            admitVersion(link, requestedVersion);
        }

        applyMidpointRanges(connector, midpointRanges);
        requireMidpointOverlap(method.getMidpointMinVersionId(), method.getMidpointMaxVersionId(), connector);
        connectorRepository.save(connector);
    }

    /** The ranges the modal sent, by version; each must start no later than it ends. */
    private static Map<String, ConnectorVersionMidpointDto> midpointRangesByVersion(EditConnectorDto dto) {
        Map<String, ConnectorVersionMidpointDto> ranges = new HashMap<>();
        if (dto.midpointRanges() != null) {
            for (ConnectorVersionMidpointDto range : dto.midpointRanges()) {
                if (range != null && range.version() != null && !range.version().isBlank()) {
                    MidpointRanges.requireOrdered(range.midpointMinVersion(), range.midpointMaxVersion());
                    ranges.put(range.version().trim(), range);
                }
            }
        }
        return ranges;
    }

    /** Writes the sent ranges onto the connector's version rows, matched by version; the rest keep theirs. */
    private static void applyMidpointRanges(Connector connector, Map<String, ConnectorVersionMidpointDto> ranges) {
        for (ConnectorVersion cv : connector.getConnectorVersions()) {
            ConnectorVersionMidpointDto range = ranges.get(ConnectorVersions.versionOf(cv));
            if (range != null) {
                cv.setMidpointMinVersionId(range.midpointMinVersion());
                cv.setMidpointMaxVersionId(range.midpointMaxVersion());
            }
        }
    }

    /**
     * Widens the link's version range just enough to take in {@code version}: the method uses the
     * newest version its max admits, so a revision edited onto a version past its max would go on
     * using an older one.
     */
    private static void admitVersion(IntegrationMethodConnector link, String version) {
        String max = link.getConnectorMaxVersion();
        if (max != null && !max.isBlank() && ConnectorVersions.compare(version, max) > 0) {
            link.setConnectorMaxVersion(version);
        }
        String min = link.getConnectorMinVersion();
        if (min == null || min.isBlank() || ConnectorVersions.compare(version, min) < 0) {
            link.setConnectorMinVersion(version);
        }
    }

    private static boolean isUnbuiltDraft(ConnectorVersion cv) {
        if (cv == null || !UNDER_REVIEW.contains(cv.getLifecycleState())) {
            return false;
        }
        ConnectorBundleVersion cbv = cv.getConnectorBundleVersion();
        return cbv == null || cbv.getArtifactUrl() == null || cbv.getArtifactUrl().isBlank();
    }

    /**
     * Removes a draft connector version, and its bundle version once no connector version of the
     * bundle is left on it. Both parents hold it with orphanRemoval, so it leaves through the collections.
     */
    private static void dropDraftVersion(Connector connector, ConnectorVersion cv) {
        ConnectorBundleVersion cbv = cv.getConnectorBundleVersion();
        connector.getConnectorVersions().remove(cv);
        if (cbv == null) {
            return;
        }
        cbv.getConnectorVersions().remove(cv);
        ConnectorBundle bundle = cbv.getConnectorBundle();
        if (bundle != null && cbv.getLifecycleState() != LifecycleType.ACTIVE && cbv.getConnectorVersions().isEmpty()) {
            bundle.getBundleVersions().remove(cbv);
        }
    }

    /** The version a connector is at, falling back to the connector's own revision. */
    private static String versionOf(Connector connector, ConnectorVersion version) {
        return firstNonBlank(versionKeyOf(version), connector.getRevision());
    }

    /**
     * The version a compatibility range starts at when none is given: the newest published one, else
     * the newest at all. Not the revision, which is a record counter every connector starts at 1.0.
     */
    private static String currentVersionOf(Connector connector) {
        Comparator<ConnectorVersion> newest = Comparator.comparing(ConnectorVersion::getId,
                Comparator.nullsFirst(Comparator.naturalOrder()));
        ConnectorVersion current = connector.getConnectorVersions().stream()
                .filter(cv -> cv.getLifecycleState() == LifecycleType.ACTIVE)
                .max(newest)
                .orElseGet(() -> connector.getConnectorVersions().stream().max(newest).orElse(null));
        return versionOf(connector, current);
    }

    /**
     * The version row an edit was made against - the one the editor was shown. Falls back to the
     * newest when the request does not name it, which is also what every caller got before it could:
     * the connector list shows one entry per connector at its newest row, so the two coincide until
     * some screen offers a different one.
     */
    private static ConnectorVersion baseVersionOf(Connector connector, String baseVersion) {
        if (baseVersion == null || baseVersion.isBlank()) {
            return newestVersionOf(connector);
        }
        String wanted = baseVersion.trim();
        return connector.getConnectorVersions().stream()
                .filter(cv -> cv.getConnectorBundleVersion() != null)
                .filter(cv -> wanted.equals(versionKeyOf(cv)))
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .orElseGet(() -> newestVersionOf(connector));
    }

    /**
     * The connector's current version row: ids are sequence-assigned, so max id is the newest.
     */
    private static ConnectorVersion newestVersionOf(Connector connector) {
        return connector.getConnectorVersions().stream()
                .filter(cv -> cv.getConnectorBundleVersion() != null)
                .max(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .orElse(null);
    }

    /**
     * Folds a copy-on-write clone back into the connector it was cloned from, when the two still live
     * in the same bundle; only a clone that moved to a different bundle stays standing beside it.
     *
     * @return the connector the method is linked to afterwards
     */
    private Connector mergeCloneIntoOriginal(IntegrationMethod method,
                                             IntegrationMethodConnector link, Connector clone) {
        Integer originId = clone.getClonedFrom();
        if (originId == null) {
            return clone;
        }

        // cloned_from carries no foreign key, so it outlives what it points at: absorbOriginalIntoClone
        // deletes originals and repoints the siblings it can find. Anything it missed arrives here, as
        // does a pointer to self; either way the clone is simply no longer a copy of anything.
        Connector original = connectorRepository.findById(originId).orElse(null);
        if (original == null || original.getId().equals(clone.getId())) {
            clone.setClonedFrom(null);
            connectorRepository.save(clone);
            return clone;
        }

        // Newest on both sides, which is the version the edit worked from: the connector list shows one
        // entry per connector at its newest row (ApplicationMapper), and that is what the modal loads.
        // Listing versions individually would have to bring a version id with the edit, and change this.
        ConnectorVersion cloneCv = newestVersionOf(clone);
        ConnectorVersion origCv = newestVersionOf(original);

        String cloneVersion = versionOf(clone, cloneCv);
        String origVersion = versionOf(original, origCv);

        // Both are persisted connectors and connector_bundle_id is NOT NULL, so neither bundle is null.
        ConnectorBundle cloneBundle = clone.getConnectorBundle();
        ConnectorBundle origBundle = original.getConnectorBundle();
        boolean sameBundle = Objects.equals(cloneBundle != null ? cloneBundle.getBundleName() : null,
                origBundle != null ? origBundle.getBundleName() : null);
        if (cloneVersion == null || !sameBundle) {
            return clone;
        }
        if (!Objects.equals(cloneVersion, origVersion)) {
            return absorbOriginalIntoClone(clone, cloneBundle, original, origBundle);
        }

        original.setDisplayName(clone.getDisplayName());
        ownershipService.copyMaintainer(clone, original);
        original.setDescription(clone.getDescription());
        original.setFullyQualifiedClassName(clone.getFullyQualifiedClassName());
        original.setRevision(clone.getRevision());
        if (origBundle != null && cloneBundle != null) {
            origBundle.setDisplayName(cloneBundle.getDisplayName());
            ownershipService.copyMaintainer(cloneBundle, origBundle);
            origBundle.setTicketingLink(cloneBundle.getTicketingLink());
            origBundle.setProjectHomepage(cloneBundle.getProjectHomepage());
            connectorBundleRepository.save(origBundle);
        }
        if (origCv != null && cloneCv != null) {
            // Same version: rewrite the original's matching build rows with the corrected values.
            ownershipService.copyMaintainer(cloneCv, origCv);
            origCv.setFullyQualifiedClassName(cloneCv.getFullyQualifiedClassName());
            origCv.setMidpointMinVersionId(cloneCv.getMidpointMinVersionId());
            origCv.setMidpointMaxVersionId(cloneCv.getMidpointMaxVersionId());
            ConnectorBundleVersion origCbv = origCv.getConnectorBundleVersion();
            ConnectorBundleVersion cloneCbv = cloneCv.getConnectorBundleVersion();
            if (origCbv != null && cloneCbv != null) {
                ownershipService.copyMaintainer(cloneCbv, origCbv);
                origCbv.setBrowseLink(cloneCbv.getBrowseLink());
                origCbv.setPathToProject(cloneCbv.getPathToProject());
                origCbv.setCommitTag(cloneCbv.getCommitTag());
                origCbv.setBuildFramework(cloneCbv.getBuildFramework());
                connectorBundleVersionRepository.save(origCbv);
            }
            deleteCapabilitiesOfConnectorVersion(origCv);
            cloneCapabilitiesOfConnectorVersion(cloneCv, origCv);
            connectorVersionRepository.save(origCv);
        }
        // The midPoint range can be edited on any version, not only the newest: carry every one back.
        for (ConnectorVersion edited : clone.getConnectorVersions()) {
            String version = ConnectorVersions.versionOf(edited);
            original.getConnectorVersions().stream()
                    .filter(cv -> Objects.equals(ConnectorVersions.versionOf(cv), version))
                    .forEach(cv -> {
                        cv.setMidpointMinVersionId(edited.getMidpointMinVersionId());
                        cv.setMidpointMaxVersionId(edited.getMidpointMaxVersionId());
                    });
        }
        connectorRepository.save(original);

        link.setConnector(original);
        integrationMethodRepository.save(method);
        connectorRepository.delete(clone);
        if (cloneBundle != null) {
            connectorBundleRepository.delete(cloneBundle);
        }
        log.info("Folded metadata-edit clone {} back into connector {} on approval",
                clone.getId(), original.getId());
        return original;
    }

    /**
     * Retires the original connector in favour of a version-bump clone: the clone is already the
     * complete graph, so everything still pointing at the original is moved onto it and the
     * original is deleted.
     */
    private Connector absorbOriginalIntoClone(Connector clone, ConnectorBundle cloneBundle,
                                              Connector original, ConnectorBundle origBundle) {
        copyMissingVersions(original, clone, cloneBundle);

        moveDownloads(origBundle, cloneBundle);

        for (IntegrationMethodConnector otherLink
                : integrationMethodConnectorRepository.findByConnector_Id(original.getId())) {
            otherLink.setConnector(clone);
            integrationMethodConnectorRepository.save(otherLink);
        }

        for (Connector sibling : connectorRepository.findByClonedFrom(original.getId())) {
            if (!sibling.getId().equals(clone.getId())) {
                sibling.setClonedFrom(clone.getId());
                connectorRepository.save(sibling);
            }
        }

        connectorRepository.delete(original);
        connectorRepository.flush();

        if (origBundle != null && cloneBundle != null && !Objects.equals(origBundle.getId(), cloneBundle.getId())) {
            retireBundleInto(origBundle, cloneBundle);
        } else if (origBundle != null) {
            connectorBundleRepository.delete(origBundle);
            connectorBundleRepository.flush();
        }

        Connector survivor = reload(clone);
        survivor.setClonedFrom(null);
        connectorRepository.save(survivor);
        log.info("Version-bump clone {} replaced connector {} on approval", survivor.getId(), original.getId());
        return survivor;
    }

    /**
     * Empties the retired connector's bundle into the surviving clone's bundle and deletes it, so the
     * catalog never holds two bundles claiming the same {@code bundle_name}.
     */
    private void retireBundleInto(ConnectorBundle source, ConnectorBundle target) {
        Map<String, ConnectorBundleVersion> twins = mapOfConnectorVersionsByVersion(target);
        List<ConnectorBundleVersion> sourceVersions = List.copyOf(source.getBundleVersions());

        int shared = 0;
        for (ConnectorBundleVersion cbv : sourceVersions) {
            String key = versionKeyOf(cbv);
            ConnectorBundleVersion twin = key != null ? twins.get(key) : null;
            if (twin == null) {
                continue;
            }
            connectorVersionRepository.moveAllToBundleVersion(cbv, twin);
            connectorBundleVersionRepository.deleteRow(cbv.getId(), cbv.getRevision());
            shared++;
        }
        connectorBundleVersionRepository.moveAllToBundle(source, target);
        int connectors = connectorRepository.moveAllToBundle(source, target);
        connectorBundleRepository.deleteRow(source.getId());

        log.info("Retired connector bundle {} into {} ({}): moved {} sibling connector(s), "
                        + "{} of {} version(s) merged into an existing one",
                source.getId(), target.getId(), target.getBundleName(),
                connectors, shared, sourceVersions.size());
    }

    /**
     * Fetches a connector again, so it is managed with loadable collections. A no-op for one that
     * already is; it matters after {@link #retireBundleInto}, whose bulk updates clear the persistence
     * context and detach every connector loaded before them.
     */
    private Connector reload(Connector connector) {
        if (connector == null || connector.getId() == null) {
            return connector;
        }
        return connectorRepository.findById(connector.getId()).orElse(connector);
    }

    /**
     * Indexes a bundle's versions by the key its versions are matched on across bundles.
     */
    private static Map<String, ConnectorBundleVersion> mapOfConnectorVersionsByVersion(ConnectorBundle bundle) {
        Map<String, ConnectorBundleVersion> index = new HashMap<>();
        if (bundle == null) {
            return index;
        }
        for (ConnectorBundleVersion cbv : bundle.getBundleVersions()) {
            String key = versionKeyOf(cbv);
            if (key != null) {
                index.putIfAbsent(key, cbv);
            }
        }
        return index;
    }

    /**
     * Repoints the download history of {@code from}'s bundle versions onto {@code to}'s matching ones.
     */
    private void moveDownloads(ConnectorBundle from, ConnectorBundle to) {
        if (from == null || to == null) {
            return;
        }
        Map<String, ConnectorBundleVersion> targets = mapOfConnectorVersionsByVersion(to);
        for (ConnectorBundleVersion cbv : from.getBundleVersions()) {
            String key = versionKeyOf(cbv);
            ConnectorBundleVersion target = key != null ? targets.get(key) : null;
            if (target == null) {
                continue;
            }
            for (Download download : downloadRepository.findByConnectorBundleVersion(cbv)) {
                download.setConnectorBundleVersion(target);
                downloadRepository.save(download);
            }
        }
    }

    /**
     * Copies every version {@code from} carries that {@code to} does not onto {@code to} and its bundle.
     */
    private void copyMissingVersions(Connector from, Connector to, ConnectorBundle toBundle) {
        Set<String> existing = to.getConnectorVersions().stream()
                .map(ConnectorUploadService::versionKeyOf)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));

        // The dedupe below is first-wins, so the order decides which row a duplicated version key is
        // copied from. Oldest id first makes that the earliest row, and the copy order reproducible.
        List<ConnectorVersion> ordered = from.getConnectorVersions().stream()
                .sorted(java.util.Comparator.comparingInt(ConnectorVersion::getId))
                .toList();

        for (ConnectorVersion srcCv : ordered) {
            String version = versionKeyOf(srcCv);
            if (version == null || !existing.add(version)) {
                continue;
            }

            ConnectorBundleVersion srcCbv = srcCv.getConnectorBundleVersion();
            ConnectorBundleVersion cbv = null;
            if (srcCbv != null && toBundle != null) {
                // The bundle may already hold a row for this version without a connector version on it
                // (one left empty by a dropped draft); a second row would break its unique version key.
                cbv = srcCbv.getBundleVersion() == null ? null : connectorBundleVersionRepository
                        .findByConnectorBundleIdAndBundleVersion(toBundle.getId(), srcCbv.getBundleVersion())
                        .orElse(null);
                if (cbv == null) {
                    cbv = ConnectorBundleVersion.createConnectorBundleVersion(srcCbv, toBundle);
                    cbv = connectorBundleVersionRepository.save(cbv);
                    toBundle.getBundleVersions().add(cbv);
                } else {
                    // Such a row is a draft copy of this very source; it takes the source's state, as a copy would.
                    cbv.setLifecycleState(srcCbv.getLifecycleState());
                }
            }

            ConnectorVersion cv = ConnectorVersion.createConnectorVersion(srcCv, to, cbv);
            cv = connectorVersionRepository.save(cv);
            to.getConnectorVersions().add(cv);

            deleteCapabilitiesOfConnectorVersion(cv);
            cloneCapabilitiesOfConnectorVersion(srcCv, cv);
            connectorVersionRepository.save(cv);
        }
    }

    /**
     * The user-facing version a connector version row carries: its bundle version, else its revision.
     */
    private static String versionKeyOf(ConnectorVersion cv) {
        if (cv == null) {
            return null;
        }
        ConnectorBundleVersion cbv = cv.getConnectorBundleVersion();
        return firstNonBlank(cbv != null ? cbv.getBundleVersion() : null, cv.getRevision());
    }

    /**
     * The same key read off the bundle version row itself.
     */
    private static String versionKeyOf(ConnectorBundleVersion cbv) {
        if (cbv == null) {
            return null;
        }
        return firstNonBlank(cbv.getBundleVersion(), cbv.getRevision());
    }

    private void deleteCapabilitiesOfConnectorVersion(ConnectorVersion connectorVersion) {
        if (connectorVersion.getCapabilities() != null && !connectorVersion.getCapabilities().isEmpty()) {
            connVersionCapabilityRepository.deleteAll(connectorVersion.getCapabilities());
            connectorVersion.getCapabilities().clear();
        }
    }

    /**
     * Rewrites an existing connector version (+ its bundle version) with the edited build data. The
     * maintainer is not among it: it describes the connector, not a build.
     *
     * @param className the resolved class name (blank means "unchanged", never "clear it")
     * @param commitTag the resolved commit hash, resolved the same way
     */
    private void applyVersionEdit(ConnectorVersion cv, ConnectorBundleVersion cbv, EditConnectorDto dto,
                                  String className, String commitTag, String errorMessage) {
        ownershipService.assignMaintainer(cv, dto.maintainer());
        cv.setFullyQualifiedClassName(className);
        cv.setErrorMessage(errorMessage);
        if (cbv != null) {
            ownershipService.assignMaintainer(cbv, dto.maintainer());
            cbv.setBrowseLink(dto.projectHomepage());  // one link, not two - see createBundleVersion
            // Optional (blank = repository root), so unlike the identifiers a blank value clears it.
            cbv.setPathToProject(emptyToNull(dto.pathToProject()));
            cbv.setCommitTag(commitTag);
            if (dto.buildFramework() != null) {
                cbv.setBuildFramework(dto.buildFramework());
            }
            connectorBundleVersionRepository.save(cbv);
        }
        connectorVersionRepository.save(cv);
        replaceConnectorVersionCapabilities(cv, dto.connectorCapabilities());
    }

    private void replaceConnectorVersionCapabilities(ConnectorVersion connectorVersion,
                                                     List<IntegrationMethodCapabilityGroupDto> groups) {
        // Remove existing capabilities (items cascade away via orphanRemoval)
        deleteCapabilitiesOfConnectorVersion(connectorVersion);
        saveConnectorVersionCapabilities(groups, connectorVersion);
    }

    /**
     * Whether the bundle is still on its first version — the state in which the author is filling the
     * bundle in rather than changing what consumers of an earlier version already have.
     */
    private static boolean isInitialVersion(ConnectorBundle bundle) {
        return bundle == null || bundle.getBundleVersions().size() <= 1;
    }

    /**
     * Rejects an edit that would change what identifies the bundle rather than describe it: the
     * license every consumer of an earlier version already accepted, and the repository the artifact
     * is built from. Both are settled with the first version and fixed afterwards.
     */
    private static void assertFixedFieldsUnchanged(ConnectorBundle bundle, EditConnectorDto dto) {
        if (isInitialVersion(bundle)) {
            return;
        }
        if (dto.license() != null && bundle.getLicense() != null && dto.license() != bundle.getLicense()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The license is fixed after the first version of a connector bundle.");
        }
        if (identifierDiffers(dto.gitCloneUrl(), bundle.getGitCloneUrl())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The git clone URL is fixed after the first version of a connector bundle.");
        }
    }

    private static boolean identifierDiffers(String incoming, String current) {
        if (incoming == null || incoming.isBlank()) {
            return false;
        }
        return !incoming.trim().equals(current == null ? "" : current.trim());
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    /**
     * Jenkins job parameters are a Map of non-null strings, so a missing value goes as "".
     */
    private static String blankIfNull(String value) {
        return value == null ? "" : value;
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    /**
     * Next available major version for a method: one higher than the largest major across ALL of the
     * method's existing revisions, with the minor reset to 0. Creating a new version from any base
     * revision therefore never collides with an existing major (1.0 + 2.0 present -> 3.0).
     */
    private String nextMajorRevision(UUID methodId, UUID applicationId) {
        int maxMajor = integrationMethodRepository.findByApplicationId(applicationId).stream()
                .filter(m -> m.getId().equals(methodId))
                .mapToInt(m -> parseMajor(m.getRevision()))
                .max()
                .orElse(0);
        return (maxMajor + 1) + ".0";
    }

    /**
     * Minor bump: keeps the major segment and increments the minor (1.1 -> 1.2, "1" -> "1.1").
     */
    private String bumpMinorRevision(String revision) {
        return parseMajor(revision) + "." + (parseMinor(revision) + 1);
    }

    private int parseMajor(String revision) {
        if (revision == null || revision.isBlank()) {
            return 1;
        }
        try {
            return Integer.parseInt(revision.split("\\.")[0]);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private int parseMinor(String revision) {
        if (revision == null || revision.isBlank()) {
            return 0;
        }
        String[] parts = revision.split("\\.");
        if (parts.length < 2) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void saveIntegrationMethodCapabilities(UploadIntegrationDto dto, IntegrationMethod integrationMethod) {
        saveIntegrationMethodCapabilities(dto.integrationMethodCapabilities(), integrationMethod);
    }

    private void saveConnectorVersionCapabilities(UploadIntegrationDto dto, ConnectorVersion connectorVersion) {
        saveConnectorVersionCapabilities(dto.connectorCapabilities(), connectorVersion);
    }

    private void saveConnectorVersionCapabilities(List<IntegrationMethodCapabilityGroupDto> groups, ConnectorVersion connectorVersion) {
        if (groups == null || groups.isEmpty()) {
            return;
        }

        for (IntegrationMethodCapabilityGroupDto group : groups) {
            if ((!group.resourceWide() && (group.objectClass() == null || group.objectClass().isBlank()))
                    || group.capabilityNames() == null || group.capabilityNames().isEmpty()) {
                continue;
            }

            ConnVersionCapability cap = new ConnVersionCapability();
            cap.setObjectClass(group.resourceWide() ? ConnVersionCapability.RESOURCE_WIDE_LABEL : group.objectClass());
            cap.setResourceWide(group.resourceWide());
            cap.setConnectorVersion(connectorVersion);
            cap = connVersionCapabilityRepository.save(cap);

            final Integer capId = cap.getId();
            for (String capabilityName : group.capabilityNames()) {
                capabilityRepository.findByName(capabilityName).ifPresent(capability -> {
                    ConnVersionCapabilityItem item = new ConnVersionCapabilityItem();
                    item.setConnVersionCapabilityId(capId);
                    item.setCapabilityId(capability.getId());
                    connVersionCapabilityItemRepository.save(item);
                });
            }
        }
    }

    private void persistEntities(ApplicationResolution appRes, UploadResolution uploadRes) {
        applicationRepository.save(appRes.application());
        integrationMethodRepository.save(uploadRes.integrationMethod());
    }

    private void persistEntities(UploadResolution uploadRes,
                                 ConnectorBundleVersion bundleVersion, ConnectorVersion connectorVersion) {
        if (uploadRes.bundle().getId() == null) {
            connectorBundleRepository.save(uploadRes.bundle());
        }
        if (bundleVersion.getId() == null) {
            connectorBundleVersionRepository.save(bundleVersion);
        }
        connectorRepository.save(uploadRes.connector());
        connectorVersionRepository.save(connectorVersion);
    }
}
