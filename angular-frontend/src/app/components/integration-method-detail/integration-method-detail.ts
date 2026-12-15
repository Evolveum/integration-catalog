/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { Component, OnInit, signal, computed, inject, ViewChild } from '@angular/core';
import { PageTitleService } from '../../services/page-title.service';
import { ActivatedRoute, Router } from '@angular/router';
import { CommonModule, DatePipe } from '@angular/common';
import { ApplicationService, ConnectorWithoutDownload, SupportTicket } from '../../services/application.service';
import { AuthService, UserRole } from '../../services/auth.service';
import { LicenseTypeService } from '../../services/license-type.service';
import { PageHeader } from '../page-header/page-header';
import { ApprovalConfirmModal } from '../approval-confirm-modal/approval-confirm-modal';
import { StartReviewModal } from '../start-review-modal/start-review-modal';
import { DownloadInfoModal } from '../download-info-modal/download-info-modal';
import { DownloadMidpointModal } from '../download-midpoint-modal/download-midpoint-modal';
import { ManualFillModal } from '../manual-fill-modal/manual-fill-modal';
import { ConnectorVersionMidpoint, ImplementationListItem } from '../../models/implementation-list-item.model';
import { isArtifactUrllessConnector, isObsoleteConnector } from '../../models/connector-tag.model';
import { CapabilityState, hasLogoDetail, IntegrationMethodObjectCapabilities, MidpointVersion, ObjectClassCapability } from '../../models/application-detail.model';
import { Maintainer, maintainerLabel } from '../../models/maintainer.model';
import { ToastService } from '../../services/toast.service';
import { formatCapabilityLabel } from '../../core/capability-label';
import { showErrorPage } from '../../core/error-page';
import { MarkdownPipe } from '../../core/markdown.pipe';
import { formatMidpointRange } from '../../core/midpoint-range';
import { wantedMidpointVersionIds } from '../../core/wanted-midpoint-versions';
import { ApplicationsListStateService } from '../../services/applications-list-state.service';
import { SupportTier, supportTierLabel } from '../../core/support-tier';
import { NewTabRouteDirective } from '../../directives/new-tab-route.directive';

@Component({
  selector: 'app-integration-method-detail',
  standalone: true,
  imports: [CommonModule, PageHeader, ApprovalConfirmModal, StartReviewModal, DownloadInfoModal, DownloadMidpointModal, ManualFillModal,
    MarkdownPipe, NewTabRouteDirective],
  templateUrl: './integration-method-detail.html',
  styleUrls: ['./integration-method-detail.scss']
})
export class IntegrationMethodDetail implements OnInit {
  protected readonly loading = signal<boolean>(true);
  protected readonly appId = signal<string>('');
  protected readonly appName = signal<string>('');
  protected readonly appHasLogo = signal<boolean>(false);
  protected readonly logoLoadError = signal<boolean>(false);
  protected readonly versionId = signal<string>('');

  // Read-only method fields
  protected readonly methodName = signal<string>('');
  protected readonly methodVersion = signal<string>('');
  protected readonly methodDescription = signal<string>('');
  protected readonly methodLimitations = signal<string>('');
  protected readonly methodTypes = signal<string[]>([]);
  protected readonly supportTier = signal<SupportTier | null>(null);
  protected readonly supportTierLabel = supportTierLabel;
  protected readonly specificCapabilities = signal<IntegrationMethodObjectCapabilities[]>([]);
  protected readonly selectedCapsObject = signal<string>('');
  protected readonly selectedObjectCapabilities = computed(() =>
    this.specificCapabilities().find(o => o.objectClass === this.selectedCapsObject())?.capabilities ?? []
  );
  protected readonly capabilityStates: Record<CapabilityState, { label: string; icon: string }> = {
    YES: { label: 'Supported', icon: 'fa-circle-check' },
    NO: { label: 'Not supported', icon: 'fa-circle-xmark' },
    UNKNOWN: { label: 'Unknown', icon: 'fa-circle-question' }
  };
  protected readonly methodTutorial = signal<string>('');
  protected readonly tutorialFiles = signal<string[]>([]);

  // Lifecycle state of the opened revision; the footer actions (Edit and upgrade, Download)
  // are only offered for published (ACTIVE) methods.
  protected readonly methodLifecycleState = signal<string | null>(null);
  protected readonly isActive = computed(() => this.methodLifecycleState() === 'ACTIVE');
  // An in-review ("Awaiting approval") method offers Start review to superusers; once a review is
  // started the revision is REVIEWING and offers Approve/Reject instead.
  protected readonly isInReview = computed(() => this.methodLifecycleState() === 'IN_REVIEW');
  protected readonly isReviewing = computed(() => this.methodLifecycleState() === 'REVIEWING');
  protected readonly isProcessingApproval = signal<boolean>(false);
  protected readonly approvalError = signal<string>('');

  // Which confirmation modal is open (null = none); the modal component owns the two-step flow.
  protected readonly confirmMode = signal<'approve' | 'reject' | null>(null);
  protected readonly methodAuthor = signal<string>('');
  // Submitted-for-review date = integration_method.created_at, formatted like "May 20, 2026".
  protected readonly methodCreatedAt = signal<string | null>(null);
  private readonly datePipe = new DatePipe('en-US');
  protected readonly submittedDate = computed(() =>
    this.datePipe.transform(this.methodCreatedAt(), 'MMMM d, yyyy') || '—');
  // Support-portal work package opened when this revision was submitted. Null until loaded, and
  // it stays null for a revision that has none or for a viewer not entitled to see it.
  protected readonly supportTicket = signal<SupportTicket | null>(null);
  protected readonly ticketId = computed(() => this.supportTicket()?.ticketId ?? null);
  protected readonly ticketUrl = computed(() => this.supportTicket()?.url ?? null);
  // Reviewer of a REVIEWING revision: reviewed_by is set at start-review, and updated is
  // bumped by that same state flip (the row is then edit-locked, so it stays = review start).
  protected readonly reviewerName = signal<string>('');
  protected readonly methodUpdated = signal<string | null>(null);
  protected readonly reviewStartDate = computed(() =>
    this.datePipe.transform(this.methodUpdated(), 'MMMM d, yyyy') || '—');

  protected readonly confirmMethodName = computed(() => this.methodName() || '—');
  protected readonly submittedByLabel = computed(() =>
    `${this.methodAuthor() || '—'} · ${this.submittedDate()}`
  );

  // Ownership of the opened revision, used to gate the "Edit and upgrade" action. The server
  // enforces the same rule; hiding the button just avoids offering an action that would be rejected.
  protected readonly methodMaintainer = signal<Maintainer | null>(null);
  protected readonly methodMaintainerLabel = computed(() => maintainerLabel(this.methodMaintainer()));
  protected readonly canEdit = computed(() =>
    this.authService.canEdit(this.methodMaintainer(), this.methodLifecycleState(), this.methodAuthor()));

  // Supported midPoint version range
  protected readonly midpointVersions = signal<MidpointVersion[]>([]);
  protected readonly methodMinVersionId = signal<number | null>(null);
  protected readonly methodMaxVersionId = signal<number | null>(null);
  protected readonly midpointMinVersion = computed(() => this.resolveMidpointVersion(this.methodMinVersionId()));
  protected readonly midpointMaxVersion = computed(() => this.resolveMidpointVersion(this.methodMaxVersionId()));

  // Supported application version range, as version text
  protected readonly appMinVersion = signal<string>('');
  protected readonly appMaxVersion = signal<string>('');

  // Connectors
  protected readonly connectors = signal<ImplementationListItem[]>([]);
  protected readonly isObsoleteConnector = isObsoleteConnector;
  protected readonly isArtifactUrllessConnector = isArtifactUrllessConnector;
  protected readonly expandedCaps = signal<Set<string>>(new Set());

  private readonly pageTitle = inject(PageTitleService);
  private readonly listState = inject(ApplicationsListStateService);

  constructor(
    private route: ActivatedRoute,
    private router: Router,
    private applicationService: ApplicationService,
    private authService: AuthService,
    protected toastService: ToastService
  ) {}

  ngOnInit(): void {
    const aId = this.route.snapshot.paramMap.get('appId') ?? '';
    const vId = this.route.snapshot.paramMap.get('versionId') ?? '';
    const rev = this.route.snapshot.paramMap.get('revision') ?? '';
    this.appId.set(aId);
    this.versionId.set(vId);

    this.applicationService.getMidpointVersions().subscribe({
      next: (versions) => this.midpointVersions.set(versions),
      error: () => this.midpointVersions.set([])
    });

    this.applicationService.getById(aId).subscribe({
      next: (app) => {
        this.appName.set(app.displayName);
        this.appHasLogo.set(hasLogoDetail(app));
        // A method can have several revisions sharing one id; open the one named in the route,
        // falling back to the latest if the revision is missing (e.g. an old link).
        const methods = (app.integrationMethods ?? []).filter(m => m.id === vId);
        const ver = (rev ? methods.find(m => m.revision === rev) : undefined)
          ?? methods
            .sort((a, b) => (a.revision ?? '').localeCompare(b.revision ?? '', undefined, { numeric: true }))
            .at(-1);
        if (ver) {
          this.methodName.set(ver.displayName ?? '');
          this.pageTitle.setPageTitle(`${ver.displayName || 'Integration method'} – ${app.displayName}`);
          this.methodVersion.set(ver.revision ?? '');
          this.methodLifecycleState.set(ver.lifecycleState ?? null);
          this.methodAuthor.set(ver.author ?? '');
          this.methodCreatedAt.set(ver.createdAt ?? null);
          this.reviewerName.set(ver.reviewedBy ?? '');
          this.methodUpdated.set(ver.updated ?? null);
          this.methodMaintainer.set(ver.maintainer ?? null);
          this.methodDescription.set(ver.description ?? '');
          this.methodLimitations.set(ver.limitations ?? '');
          this.methodTypes.set(ver.integMethodTypes ?? []);
          this.supportTier.set(ver.supportTier ?? null);
          this.methodTutorial.set(ver.tutorial ?? '');
          this.methodMinVersionId.set(ver.midpointMinVersionId);
          this.methodMaxVersionId.set(ver.midpointMaxVersionId);
          this.appMinVersion.set(ver.appMinVersion ?? '');
          this.appMaxVersion.set(ver.appMaxVersion ?? '');
          this.setCapabilities(ver.objectClassCapabilities);
          this.loadTutorialFiles(vId, ver.revision ?? '');
          this.loadConnectors(vId, ver.revision ?? '');
          this.loadSupportTicket(vId, ver.revision ?? '');
        } else {
          showErrorPage(this.router);
        }
      },
      error: (err) => showErrorPage(this.router, err)
    });
  }

  private setCapabilities(occs: IntegrationMethodObjectCapabilities[] | null): void {
    const specifics = (occs ?? [])
      .filter(o => (o.capabilities?.length ?? 0) > 0);
    this.specificCapabilities.set(specifics);
    this.selectedCapsObject.set(specifics[0]?.objectClass ?? '');
  }

  /** The midPoint range of the connector version this method uses; undefined while that version is not built. */
  protected usedVersionMidpointRange(c: ImplementationListItem): ConnectorVersionMidpoint | undefined {
    return c.versionMidpointRanges.find(r => r.version === c.version);
  }

  protected midpointRangeLabel(min: number | null, max: number | null): string {
    return formatMidpointRange(min, max, this.midpointVersions());
  }

  private resolveMidpointVersion(id: number | null): string {
    if (id === null) return '';
    return this.midpointVersions().find(v => v.id === id)?.version ?? '';
  }

  /**
   * Loads the revision's support ticket, but only while it is under review and only for a viewer
   * entitled to it — the endpoint answers 403 to anyone else, and asking would just log noise.
   * Any failure leaves the ticket null, which simply hides the link.
   */
  private loadSupportTicket(methodId: string, revision: string): void {
    if (!this.isInReview() && !this.isReviewing()) return;
    if (!this.canEdit()) return;
    this.applicationService.getSupportTicket(methodId, revision).subscribe({
      next: (ticket) => this.supportTicket.set(ticket),
      error: () => this.supportTicket.set(null)
    });
  }

  private loadTutorialFiles(methodId: string, revision: string): void {
    this.applicationService.listTutorialFiles(methodId, revision).subscribe({
      next: (names) => this.tutorialFiles.set(names),
      error: () => this.tutorialFiles.set([])
    });
  }

  protected tutorialFileUrl(name: string): string {
    return this.applicationService.getTutorialFileUrl(this.versionId(), this.methodVersion(), name);
  }

  private loadConnectors(methodId: string, revision: string): void {
    this.applicationService.getConnectorsForIntegrationMethod(methodId, revision).subscribe({
      next: (connectors) => {
        this.connectors.set(connectors);
        this.checkDuplicateVersions(connectors);
        this.finishLoading();
      },
      error: () => this.finishLoading()
    });
  }

  // ── Duplicate connector-version warning (reviewer aid) ────────────────────
  // Connector ids whose version already exists in the catalog on another connector with the same
  // identity (bundle name + class name). Duplicates are never blocked — the version must match the
  // Maven artifact — so this only feeds the reviewer's warning that the existing version should be
  // reused. Checked for superusers on revisions awaiting or under review.
  protected readonly duplicateVersionIds = signal<Set<number>>(new Set());

  private checkDuplicateVersions(connectors: ImplementationListItem[]): void {
    this.duplicateVersionIds.set(new Set());
    if (!this.isSuperuser() || (!this.isInReview() && !this.isReviewing())) return;
    for (const c of connectors) {
      if (c.connectorId == null || !c.bundleName || !c.version) continue;
      const id = c.connectorId;
      this.applicationService.checkVersionExists(c.bundleName, c.className || null, c.version, id).subscribe({
        next: (exists) => {
          if (exists) this.duplicateVersionIds.update(s => new Set(s).add(id));
        },
        error: () => { /* informational check only; a failure just leaves the warning off */ }
      });
    }
  }

  protected hasDuplicateVersion(c: ImplementationListItem): boolean {
    return c.connectorId != null && this.duplicateVersionIds().has(c.connectorId);
  }

  private finishLoading(): void {
    this.loading.set(false);
  }

  // Connector detail sub-sections (Repository, Framework, Source, Implementation).
  // Tracks the COLLAPSED ones so every section starts expanded (matches the design).
  protected readonly collapsedSections = signal<Set<string>>(new Set());

  protected toggleSection(key: string): void {
    this.collapsedSections.update(s => {
      const ns = new Set(s);
      ns.has(key) ? ns.delete(key) : ns.add(key);
      return ns;
    });
  }

  protected isSectionExpanded(key: string): boolean {
    return !this.collapsedSections().has(key);
  }

  protected toggleCaps(key: string): void {
    this.expandedCaps.update(s => {
      const ns = new Set(s);
      ns.has(key) ? ns.delete(key) : ns.add(key);
      return ns;
    });
  }

  protected isCapsExpanded(key: string): boolean {
    return this.expandedCaps().has(key);
  }

  // ── "Connector compatibility" modal (read-only view of the connector version range) ──
  protected readonly compatConnector = signal<ImplementationListItem | null>(null);

  protected openCompatibility(connector: ImplementationListItem): void {
    this.compatConnector.set(connector);
  }

  protected closeCompatibility(): void {
    this.compatConnector.set(null);
  }

  /** A connector's object-class capabilities, with the resource-wide group first when present. */
  protected orderedConnectorCaps(caps: ObjectClassCapability[] | null | undefined): ObjectClassCapability[] {
    return [...(caps ?? [])].sort((a, b) => (a.resourceWide ? 0 : 1) - (b.resourceWide ? 0 : 1));
  }

  /** Derive the version badge ("v1", "v2", …) from the major part of the revision. */
  protected versionBadge(revision: string | null): string {
    const major = parseInt((revision ?? '').split('.')[0], 10);
    return isNaN(major) ? 'v1' : `v${major}`;
  }

  /** Turn a build-framework enum (e.g. "MAVEN") into a friendly label ("Maven"). */
  protected formatBuildTool(value: string): string {
    if (!value) return '—';
    return value.charAt(0).toUpperCase() + value.slice(1).toLowerCase();
  }

  protected readonly licenseTypes = inject(LicenseTypeService);

  protected formatLicense(value: string): string {
    return this.licenseTypes.label(value);
  }

  protected formatCapabilityText(text: string): string {
    return formatCapabilityLabel(text);
  }

  protected getLogoUrl(): string {
    return this.applicationService.getLogoUrl(this.appId());
  }

  protected onLogoError(): void {
    this.logoLoadError.set(true);
  }

  protected showLogo(): boolean {
    return this.appHasLogo() && !this.logoLoadError();
  }

  protected goToCatalog(): void {
    this.router.navigate(['/applications']);
  }

  protected applicationRoute(): string[] {
    return ['/applications', this.appId()];
  }

  protected editRoute(): string[] {
    return ['/applications', this.appId(), 'integration-method', this.versionId(), this.methodVersion(), 'edit'];
  }

  protected goBack(): void {
    this.router.navigate(this.applicationRoute());
  }

  protected editAndUpgrade(): void {
    this.router.navigate(this.editRoute());
  }

  /** Only superusers may approve/reject an in-review revision. */
  protected isSuperuser(): boolean {
    return this.authService.currentRole() === UserRole.Superuser;
  }

  // ── Approve/Reject confirmation modal ─────────────────────────────────────
  protected openApproveConfirm(): void {
    this.openConfirm('approve');
  }

  protected openRejectConfirm(): void {
    this.openConfirm('reject');
  }

  private openConfirm(mode: 'approve' | 'reject'): void {
    this.approvalError.set('');
    this.confirmMode.set(mode);
  }

  protected closeConfirm(): void {
    if (this.isProcessingApproval()) return;
    this.confirmMode.set(null);
  }

  protected submitConfirm(): void {
    if (this.confirmMode() === 'approve') {
      this.approve();
    } else if (this.confirmMode() === 'reject') {
      this.reject();
    }
  }

  protected approve(): void {
    if (this.isProcessingApproval()) return;
    this.approvalError.set('');
    this.isProcessingApproval.set(true);
    this.applicationService.publishIntegrationMethod(this.versionId(), this.methodVersion()).subscribe({
      next: () => this.goBack(),
      error: (err) => this.handleApprovalError(err)
    });
  }

  protected reject(): void {
    if (this.isProcessingApproval()) return;
    this.approvalError.set('');
    this.isProcessingApproval.set(true);
    this.applicationService.rejectIntegrationMethod(this.versionId(), this.methodVersion()).subscribe({
      next: () => this.goBack(),
      error: (err) => this.handleApprovalError(err)
    });
  }

  // ── Manual fill (from the approve modal) ──
  @ViewChild(ApprovalConfirmModal) approvalConfirmModal?: ApprovalConfirmModal;

  protected readonly manualFillConnector = signal<ConnectorWithoutDownload | null>(null);

  protected openManualFill(connector: ConnectorWithoutDownload): void {
    this.manualFillConnector.set(connector);
  }

  protected closeManualFill(): void {
    this.manualFillConnector.set(null);
  }

  protected onManualFillSuccess(): void {
    this.closeManualFill();
    this.approvalConfirmModal?.onManualFillSuccess();
  }

  // Stops an ongoing review: flips REVIEWING back to IN_REVIEW (no confirmation modal).
  protected readonly isProcessingStopReview = signal<boolean>(false);

  protected stopReview(): void {
    if (this.isProcessingStopReview()) return;
    this.isProcessingStopReview.set(true);
    this.applicationService.stopReviewIntegrationMethod(this.versionId(), this.methodVersion()).subscribe({
      next: () => {
        this.isProcessingStopReview.set(false);
        // Mirror the backend: back to IN_REVIEW with no reviewer, so the footer swaps to Start review.
        this.methodLifecycleState.set('IN_REVIEW');
        this.reviewerName.set('');
      },
      error: (err) => {
        console.error('Stop review failed', err);
        this.isProcessingStopReview.set(false);
        const e = err as { error?: { message?: string } | string; message?: string };
        const message = (typeof e?.error === 'object' ? e.error?.message : e?.error) || e?.message;
        this.toastService.show('Stop review failed', message || 'The action failed. Please try again.', 'danger');
      }
    });
  }

  private handleApprovalError(err: unknown): void {
    console.error('Approval action failed', err);
    this.isProcessingApproval.set(false);
    const e = err as { error?: { message?: string } | string; message?: string };
    const message = (typeof e?.error === 'object' ? e.error?.message : e?.error) || e?.message;
    this.approvalError.set(message || 'The action failed. Please try again.');
  }

  // ── Start-review confirmation modal ───────────────────────────────────────
  // Flips IN_REVIEW -> REVIEWING (locking it for editing); only then do Approve/Reject appear.
  protected readonly isStartReviewOpen = signal<boolean>(false);
  protected readonly isProcessingStartReview = signal<boolean>(false);
  protected readonly startReviewError = signal<string>('');

  protected openStartReview(): void {
    this.startReviewError.set('');
    this.isStartReviewOpen.set(true);
  }

  protected closeStartReview(): void {
    if (this.isProcessingStartReview()) return;
    this.isStartReviewOpen.set(false);
  }

  protected submitStartReview(): void {
    if (this.isProcessingStartReview()) return;
    this.startReviewError.set('');
    this.isProcessingStartReview.set(true);
    this.applicationService.startReviewIntegrationMethod(this.versionId(), this.methodVersion()).subscribe({
      next: () => {
        this.isProcessingStartReview.set(false);
        this.isStartReviewOpen.set(false);
        // The page is read-only; flip the local state so the footer swaps to Approve/Reject.
        this.methodLifecycleState.set('REVIEWING');
      },
      error: (err) => {
        console.error('Start review failed', err);
        this.isProcessingStartReview.set(false);
        const e = err as { error?: { message?: string } | string; message?: string };
        const message = (typeof e?.error === 'object' ? e.error?.message : e?.error) || e?.message;
        this.startReviewError.set(message || 'The action failed. Please try again.');
      }
    });
  }

  // Post-download help modal (where to copy the connectors in midPoint home)
  protected readonly isDownloadInfoOpen = signal<boolean>(false);
  protected readonly downloadInfoFileName = signal<string>('');
  protected readonly downloadInfoFileSize = signal<number | null>(null);
  protected readonly isDownloadPreparing = signal<boolean>(false);

  /**
   * The bundle is built for one midPoint version, so every connector comes in the version that works
   * with it. The application's filters narrow the choice; one filtered version the method runs on is
   * taken without asking.
   */
  protected downloadConnector(): void {
    this.downloadPicker.set({ id: this.versionId(), revision: this.methodVersion(),
      wantedIds: wantedMidpointVersionIds(this.appId(), this.listState) });
  }

  /** The method whose download waits for a midPoint version to be picked. */
  protected readonly downloadPicker = signal<{ id: string; revision: string; wantedIds: number[] } | null>(null);

  protected onDownloadMidpointChosen(midpointVersionId: number | null): void {
    const picked = this.downloadPicker();
    this.downloadPicker.set(null);
    if (picked) {
      this.startDownload(picked.id, picked.revision, midpointVersionId);
    }
  }

  private startDownload(methodId: string, revision: string, midpointVersionId: number | null): void {
    // Open right away: building the bundle can take a while and the click must show a reaction.
    this.downloadInfoFileName.set('');
    this.downloadInfoFileSize.set(null);
    this.isDownloadPreparing.set(true);
    this.isDownloadInfoOpen.set(true);
    this.applicationService.downloadBundle(methodId, revision, midpointVersionId).subscribe({
      next: (result) => {
        if (result.warning) {
          this.toastService.show(
            'Download warning',
            result.warning,
            'warning'
          )
        }
        this.downloadInfoFileName.set(result.fileName);
        this.downloadInfoFileSize.set(result.size);
        this.isDownloadPreparing.set(false);
      },
      error: () => {
        this.isDownloadPreparing.set(false);
        this.isDownloadInfoOpen.set(false);
        this.toastService.show(
          'Download error',
          'Failed to download the bundle. Please try again.',
          'danger');
      }
    });
  }
}
