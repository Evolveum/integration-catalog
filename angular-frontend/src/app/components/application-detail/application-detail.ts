/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { Component, OnInit, OnDestroy, signal, computed, inject, ViewChild } from '@angular/core';
import { PageTitleService } from '../../services/page-title.service';
import { ActivatedRoute, Router } from '@angular/router';
import { CommonModule, DatePipe } from '@angular/common';
import { ApplicationService } from '../../services/application.service';
import { ApplicationDetail as ApplicationDetailModel, hasLogoDetail, IncludedConnector, IntegrationMethod, MidpointVersion, ObjectClassCapability } from '../../models/application-detail.model';
import { isObsoleteConnector } from '../../models/connector-tag.model';
import { AuthService, UserRole } from '../../services/auth.service';
import { PageHeader } from '../page-header/page-header';
import { ApprovalConfirmModal } from '../approval-confirm-modal/approval-confirm-modal';
import { StartReviewModal } from '../start-review-modal/start-review-modal';
import { ManualFillModal } from '../manual-fill-modal/manual-fill-modal';
import { ConnectorWithoutDownload } from '../../services/application.service';
import { DownloadInfoModal } from '../download-info-modal/download-info-modal';
import { DownloadMidpointModal } from '../download-midpoint-modal/download-midpoint-modal';
import { EditApplicationModal } from '../edit-application-modal/edit-application-modal';
import { ToastService } from '../../services/toast.service';
import { ApplicationsListStateService } from '../../services/applications-list-state.service';
import { appDetailFilterKey, wantedMidpointVersionIds } from '../../core/wanted-midpoint-versions';
import { formatCapabilityLabel } from '../../core/capability-label';
import { showErrorPage } from '../../core/error-page';
import { MarkdownPipe } from '../../core/markdown.pipe';
import { BackdropCloseDirective } from '../../directives/backdrop-close.directive';
import { NewTabRouteDirective } from '../../directives/new-tab-route.directive';
import { SupportTier, supportTierLabel } from '../../core/support-tier';
import { MaintainerCategory } from '../../models/maintainer.model';

interface MethodGroup {
  id: string;
  name: string;
  types: string[];
  supportTier: SupportTier | null; // the same on every revision
  // Of the first listed revision: the latest published, else the newest draft.
  maintainer: { label: string; category: MaintainerCategory | null } | null;
  versions: IntegrationMethod[];
  publishedCount: number;
  pendingCount: number;
  usesObsoleteConnector: boolean;
}

@Component({
  selector: 'app-application-detail',
  imports: [CommonModule, PageHeader, ApprovalConfirmModal, StartReviewModal, DownloadInfoModal, DownloadMidpointModal, EditApplicationModal, ManualFillModal, MarkdownPipe, BackdropCloseDirective,
    NewTabRouteDirective],
  standalone: true,
  templateUrl: './application-detail.html',
  styleUrls: ['./application-detail.scss']
})
export class ApplicationDetail implements OnInit, OnDestroy {
  protected readonly application = signal<ApplicationDetailModel | null>(null);
  protected readonly loading = signal<boolean>(true);
  protected readonly error = signal<string | null>(null);
  // Bundle download warning toast (stays until dismissed)
  protected readonly expandedVersions = new Set<number>();
  protected readonly expandedObjectClasses = signal<Set<string>>(new Set());
  protected readonly expandedComboSections = signal<Set<string>>(new Set());
  protected readonly globalCapabilitiesExpanded = signal<boolean>(false);
  protected readonly activeEvolvumVersions = signal<any[]>([]);
  protected readonly activeCommunityVersions = signal<any[]>([]);
  protected readonly otherEvolvumVersions = signal<any[]>([]);
  protected readonly otherCommunityVersions = signal<any[]>([]);
  protected readonly activeTab = signal<'main' | 'other'>('main');
  protected readonly isFilterModalOpen = signal<boolean>(false);
  protected readonly filterState = signal<{capabilities: string[], midpointVersions: number[]}>({
    capabilities: [],
    midpointVersions: []
  });
  protected readonly midpointVersions = signal<MidpointVersion[]>([]);
  protected readonly openDropdown = signal<string | null>(null);
  protected readonly dropdownPosition = signal<{ top: number; left: number } | null>(null);
  private activeChipElement: HTMLElement | null = null;
  private scrollListener: (() => void) | null = null;
  protected readonly selectedFilterSection = signal<string>('capabilities');
  protected readonly applicationDownloadsCount = signal<number>(0);
  protected readonly logoLoadError = signal<boolean>(false);
  protected readonly versionSearchQuery = signal<string>('');
  protected readonly isContinuePressed = signal<boolean>(true);
  protected readonly allVersions = signal<any[]>([]);
  protected readonly isCancelConfirmOpen = signal<boolean>(false);
  private pendingCancelType: 'request' | 'version' | null = null;
  private pendingCancelVersion: { id: string; revision: string | null } | null = null;
  protected readonly currentPage = signal<number>(0);
  protected readonly itemsPerPage = 3;
  protected readonly expandedMethods = signal<Set<string>>(new Set());

  // Group the flat version list into method cards, keyed by the shared method UUID
  // (integration_method.id is stable across revisions; revision distinguishes versions).
  protected readonly groupedMethods = computed<MethodGroup[]>(() => {
    const groups = new Map<string, MethodGroup>();
    for (const v of this.allVersions()) {
      let group = groups.get(v.id);
      if (!group) {
        group = {
          id: v.id,
          name: v.displayName || v.connectorDisplayName || 'Integration method',
          types: v.integMethodTypes ?? [],
          supportTier: v.supportTier ?? null,
          maintainer: null,
          versions: [],
          publishedCount: 0,
          pendingCount: 0,
          usesObsoleteConnector: false
        };
        groups.set(v.id, group);
      }
      group.versions.push(v);
      if (v.connectors?.some((c: IncludedConnector) => isObsoleteConnector(c.tags))) group.usesObsoleteConnector = true;
      if (v.lifecycleState === 'ACTIVE') group.publishedCount++;
      // A revision under active review (REVIEWING) is still pending, not yet published.
      else if (v.lifecycleState === 'IN_REVIEW' || v.lifecycleState === 'REVIEWING') group.pendingCount++;
    }
    const result = Array.from(groups.values());
    result.forEach(g => {
      // For a method with multiple versions, represent it by its OLDEST version so its
      // name/identity stays stable (matching its fixed, creation-order position).
      const oldest = g.versions.reduce((a, b) => this.compareRevisions(a.revision, b.revision) <= 0 ? a : b);
      g.name = oldest.displayName || oldest.connectorDisplayName || 'Integration method';
      // Published revisions first, then the unapproved ones; newest first within each, so the
      // latest draft sits right under the published version instead of after older drafts.
      g.versions.sort((a, b) =>
        Number(b.lifecycleState === 'ACTIVE') - Number(a.lifecycleState === 'ACTIVE')
        || this.compareRevisions(b.revision, a.revision));
      const first = g.versions[0];
      g.maintainer = first.maintainerLabel
        ? { label: first.maintainerLabel, category: first.maintainer?.category ?? null }
        : null;
    });
    // Unified list in creation order (map insertion order = backend created_at ASC), independent of
    // lifecycle state — so a method keeps its position even when its state changes (e.g. on approval).
    return result;
  });

  protected readonly totalPages = computed(() => Math.ceil(this.groupedMethods().length / this.itemsPerPage));
  protected readonly pagedMethods = computed(() => {
    const start = this.currentPage() * this.itemsPerPage;
    return this.groupedMethods().slice(start, start + this.itemsPerPage);
  });

  protected toggleMethod(id: string): void {
    this.expandedMethods.update(set => {
      const next = new Set(set);
      if (next.has(id)) { next.delete(id); } else { next.add(id); }
      return next;
    });
  }

  protected isMethodExpanded(id: string): boolean {
    return this.expandedMethods().has(id);
  }

  /** Derive the version badge ("v1", "v2", …) from the major part of the revision. */
  protected versionBadge(revision: string | null): string {
    const major = parseInt((revision ?? '').split('.')[0], 10);
    return isNaN(major) ? 'v1' : `v${major}`;
  }

  private compareRevisions(a: string | null, b: string | null): number {
    const pa = (a ?? '').split('.').map(n => parseInt(n, 10) || 0);
    const pb = (b ?? '').split('.').map(n => parseInt(n, 10) || 0);
    for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
      const diff = (pa[i] || 0) - (pb[i] || 0);
      if (diff !== 0) return diff;
    }
    return 0;
  }

  protected readonly methodTypeFilter = signal<string>('all');
  protected readonly methodSearchQuery = signal<string>('');
  protected readonly methodDropdownOpen = signal<boolean>(false);

  protected readonly availableMethodTypes = signal<{ id: number; displayName: string }[]>([]);

  @ViewChild(ApprovalConfirmModal) approvalConfirmModal?: ApprovalConfirmModal;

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
    if (history.state?.showVersions) {
      this.isContinuePressed.set(true);
    }
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.restoreFilters(id);
      this.loadApplication(id);
      this.loadApplicationDownloadsCount(id);
    } else {
      this.error.set('No application ID provided');
      this.loading.set(false);
    }
    this.applicationService.getIntegrationMethodTypes().subscribe({
      next: (types) => this.availableMethodTypes.set(types),
      error: (err) => console.error('Failed to load integration method types', err)
    });
    this.applicationService.getMidpointVersions().subscribe({
      next: (versions) => this.midpointVersions.set(versions),
      error: (err) => console.error('Failed to load MidPoint versions', err)
    });
  }

  protected goBack(): void {
    this.router.navigate(['/applications']);
  }

  protected cancelVersion(id: string, revision: string | null): void {
    this.pendingCancelType = 'version';
    this.pendingCancelVersion = { id, revision };
    this.isCancelConfirmOpen.set(true);
  }

  /** Only superusers may approve (publish) an in-review revision. */
  protected isSuperuser(): boolean {
    return this.authService.currentRole() === UserRole.Superuser;
  }

  protected isReadOnly(): boolean {
    return this.authService.isReadOnly();
  }

  protected readonly supportTierLabel = supportTierLabel;

  // Featured = carries the COMMON "featured" tag; such applications fill the homepage's first row.
  protected readonly isFeatured = computed(() =>
    (this.application()?.tags ?? []).some(t => t.name === 'featured' && t.tagType === 'COMMON'));
  protected readonly isTogglingFeatured = signal<boolean>(false);

  protected toggleFeatured(): void {
    const app = this.application();
    if (!app || this.isTogglingFeatured()) return;
    const featured = !this.isFeatured();
    this.isTogglingFeatured.set(true);
    this.applicationService.setApplicationFeatured(app.id, featured).subscribe({
      next: () => {
        this.isTogglingFeatured.set(false);
        const others = (app.tags ?? []).filter(t => !(t.name === 'featured' && t.tagType === 'COMMON'));
        this.application.set({
          ...app,
          tags: featured
            ? [...others, { id: 0, name: 'featured', displayName: 'Featured', tagType: 'COMMON' }]
            : others
        });
      },
      error: (err) => {
        this.isTogglingFeatured.set(false);
        console.error('Toggling featured failed', err);
      }
    });
  }

  /** The requester may cancel their own request; a superuser may cancel any (server-enforced). */
  protected canCancelRequest(): boolean {
    if (this.isSuperuser()) return true;
    const requester = this.application()?.requester;
    const user = this.authService.currentUser();
    return !!user && !!requester && requester.trim().toLowerCase() === user.trim().toLowerCase();
  }

  /** Whether the current user may edit this method revision; see AuthService.canEdit. */
  protected canEdit(version: Pick<IntegrationMethod, 'maintainer' | 'lifecycleState' | 'author'>): boolean {
    return this.authService.canEdit(version.maintainer, version.lifecycleState, version.author);
  }

  // ── Approve/Reject confirmation modal ─────────────────────────────────────
  // The version pending confirmation, and which action; the shared modal component
  // owns the two-step flow, and the actual publish/reject happens on its confirm.
  protected readonly confirmVersion = signal<IntegrationMethod | null>(null);
  protected readonly confirmMode = signal<'approve' | 'reject' | null>(null);
  protected readonly isProcessingApproval = signal<boolean>(false);
  protected readonly approvalError = signal<string>('');
  // Submitted-for-review date = integration_method.created_at, matching the method detail page.
  private readonly datePipe = new DatePipe('en-US');

  protected readonly confirmMethodName = computed(() => {
    const v = this.confirmVersion();
    return v ? (v.displayName || 'Integration method') : '';
  });
  protected readonly confirmVersionLabel = computed(() => this.versionBadge(this.confirmVersion()?.revision ?? ''));
  protected readonly confirmSubmittedBy = computed(() => {
    const v = this.confirmVersion();
    if (!v) return '';
    const submitted = this.datePipe.transform(v.createdAt, 'MMMM d, yyyy') || '—';
    return `${v.author || '—'} · ${submitted}`;
  });

  protected openApproveConfirm(version: IntegrationMethod): void {
    this.openConfirm(version, 'approve');
  }

  protected openRejectConfirm(version: IntegrationMethod): void {
    this.openConfirm(version, 'reject');
  }

  private openConfirm(version: IntegrationMethod, mode: 'approve' | 'reject'): void {
    this.approvalError.set('');
    this.confirmVersion.set(version);
    this.confirmMode.set(mode);
  }

  protected closeConfirm(): void {
    if (this.isProcessingApproval()) return;
    this.confirmMode.set(null);
    this.confirmVersion.set(null);
  }

  protected submitConfirm(): void {
    const appId = this.application()?.id;
    const version = this.confirmVersion();
    const mode = this.confirmMode();
    if (!appId || !version || !mode || this.isProcessingApproval()) return;
    this.approvalError.set('');
    this.isProcessingApproval.set(true);
    const action$ = mode === 'approve'
      ? this.applicationService.publishIntegrationMethod(version.id, version.revision ?? '')
      : this.applicationService.rejectIntegrationMethod(version.id, version.revision ?? '');
    action$.subscribe({
      next: () => {
        this.isProcessingApproval.set(false);
        this.confirmMode.set(null);
        this.confirmVersion.set(null);
        this.loadApplication(appId);
      },
      error: (err) => {
        console.error('Approval action failed', err);
        this.isProcessingApproval.set(false);
        const e = err as { error?: { message?: string } | string; message?: string };
        const message = (typeof e?.error === 'object' ? e.error?.message : e?.error) || e?.message;
        this.approvalError.set(message || 'The action failed. Please try again.');
      }
    });
  }

  // ── Start-review confirmation modal ───────────────────────────────────────
  // Flips an IN_REVIEW revision to REVIEWING (locking it for editing); only then do the
  // approve/reject actions become available. Superuser-only, gated the same as approve/reject.
  protected readonly startReviewVersion = signal<IntegrationMethod | null>(null);
  protected readonly isProcessingStartReview = signal<boolean>(false);
  protected readonly startReviewError = signal<string>('');
  protected readonly startReviewVersionLabel = computed(() =>
    this.versionBadge(this.startReviewVersion()?.revision ?? ''));

  protected openStartReview(version: IntegrationMethod): void {
    this.startReviewError.set('');
    this.startReviewVersion.set(version);
  }

  protected closeStartReview(): void {
    if (this.isProcessingStartReview()) return;
    this.startReviewVersion.set(null);
  }

  protected submitStartReview(): void {
    const appId = this.application()?.id;
    const version = this.startReviewVersion();
    if (!appId || !version || this.isProcessingStartReview()) return;
    this.startReviewError.set('');
    this.isProcessingStartReview.set(true);
    this.applicationService.startReviewIntegrationMethod(version.id, version.revision ?? '').subscribe({
      next: () => {
        this.isProcessingStartReview.set(false);
        this.startReviewVersion.set(null);
        this.loadApplication(appId);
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

  // Stops an ongoing review: flips REVIEWING back to IN_REVIEW (direct action, no modal).
  protected readonly isProcessingStopReview = signal<boolean>(false);

  protected stopReview(version: IntegrationMethod): void {
    const appId = this.application()?.id;
    if (!appId || this.isProcessingStopReview()) return;
    this.isProcessingStopReview.set(true);
    this.applicationService.stopReviewIntegrationMethod(version.id, version.revision ?? '').subscribe({
      next: () => {
        this.isProcessingStopReview.set(false);
        this.loadApplication(appId);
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

  /** Unique key for a single version (the method id is shared across revisions). */
  private versionKey(id: string, revision: string | null): string {
    return `${id}|${revision ?? ''}`;
  }

  /**
   * Unique key for a single version row's collapsible state. The method id is shared across
   * revisions, so it must be combined with the revision — otherwise expanding a section in one
   * version row expands it in every other row of the same method.
   */
  protected rowKey(version: IntegrationMethod): string {
    return this.versionKey(version.id, version.revision);
  }

  protected cancelRequest(): void {
    this.pendingCancelType = 'request';
    this.pendingCancelVersion = null;
    this.isCancelConfirmOpen.set(true);
  }

  protected closeCancelConfirm(): void {
    this.isCancelConfirmOpen.set(false);
    this.pendingCancelType = null;
    this.pendingCancelVersion = null;
  }

  protected confirmCancel(): void {
    if (this.pendingCancelType === 'version' && this.pendingCancelVersion) {
      const appId = this.application()?.id;
      const { id, revision } = this.pendingCancelVersion;
      if (!appId) { this.closeCancelConfirm(); return; }
      this.applicationService.cancelIntegrationMethod(id, revision ?? '').subscribe({
        next: ({ applicationDeleted }) => {
          this.closeCancelConfirm();
          this.toastService.show('Request cancelled', 'The integration method has been withdrawn and deleted.', 'success');
          // The app goes with its only never-published revision, so there is no detail page to return to.
          if (applicationDeleted) {
            this.router.navigate(['/applications']);
          } else {
            this.loadApplication(appId);
          }
        },
        error: (err) => {
          console.error('Failed to cancel integration method', err);
          this.closeCancelConfirm();
          const e = err as { error?: { message?: string } | string; message?: string };
          const message = (typeof e?.error === 'object' ? e.error?.message : e?.error) || e?.message;
          this.toastService.show('Cancel request failed', message || 'The action failed. Please try again.', 'danger');
        }
      });
    } else if (this.pendingCancelType === 'request') {
      const requestId = this.application()?.requestId;
      if (!requestId) { this.closeCancelConfirm(); return; }
      this.applicationService.cancelRequest(requestId).subscribe({
        next: () => {
          this.closeCancelConfirm();
          this.toastService.show('Request cancelled', 'The application request has been cancelled.', 'success');
          this.router.navigate(['/applications']);
        },
        error: (err) => {
          console.error('Failed to cancel request', err);
          this.closeCancelConfirm();
          this.toastService.show('Cancel request failed', 'The action failed. Please try again.', 'danger');
        }
      });
    }
  }

  protected isGlobalRequest(): boolean {
    const caps = this.application()?.objectClassCapabilities;
    return !!caps && caps.length > 0 && caps.every(c => c.resourceWide);
  }

  protected isCombinedRequest(): boolean {
    const caps = this.application()?.objectClassCapabilities;
    if (!caps || caps.length === 0) return false;
    return caps.some(c => c.resourceWide) && caps.some(c => !c.resourceWide);
  }

  protected toggleComboSection(key: string): void {
    this.expandedComboSections.update(set => {
      const next = new Set(set);
      if (next.has(key)) { next.delete(key); } else { next.add(key); }
      return next;
    });
  }

  protected isComboSectionExpanded(key: string): boolean {
    return this.expandedComboSections().has(key);
  }

  // Connectors section is expanded by default, so the set tracks COLLAPSED rows.
  protected readonly collapsedConnectorSections = signal<Set<string>>(new Set());

  protected toggleConnectorsSection(key: string): void {
    this.collapsedConnectorSections.update(set => {
      const next = new Set(set);
      if (next.has(key)) { next.delete(key); } else { next.add(key); }
      return next;
    });
  }

  protected isConnectorsSectionExpanded(key: string): boolean {
    return !this.collapsedConnectorSections().has(key);
  }

  protected readonly isObsoleteConnector = isObsoleteConnector;

  /** Chip label: fully qualified class name plus the connector version, e.g. "…CsvConnector v2.9". */
  protected connectorChipLabel(c: IncludedConnector): string {
    const name = c.className || c.displayName || '';
    const shown = this.versionOnFilteredMidpoint(c.versionByMidpoint) ?? c.version;
    if (!shown) return name;
    const version = shown.toLowerCase().startsWith('v') ? shown : 'v' + shown;
    return `${name} ${version}`;
  }

  /**
   * The one midPoint version the filter is set to, or null when it is set to none or several: the
   * connector versions shown and downloaded are then the newest ones.
   */
  protected readonly filteredMidpointVersionId = computed<number | null>(() => {
    const selected = this.filterState().midpointVersions;
    return selected.length === 1 ? selected[0] : null;
  });

  /** The connector version used on the filtered midPoint version, if the filter names exactly one. */
  private versionOnFilteredMidpoint(byMidpoint: Record<string, string> | null | undefined): string | null {
    const id = this.filteredMidpointVersionId();
    return id != null ? byMidpoint?.[String(id)] ?? null : null;
  }

  protected getRequestGlobalCaps(): string[] {
    return this.application()?.objectClassCapabilities?.find(c => c.resourceWide)?.capabilities ?? [];
  }

  protected getRequestSpecificOccs(): ObjectClassCapability[] {
    return this.application()?.objectClassCapabilities?.filter(c => !c.resourceWide) ?? [];
  }

  protected toggleObjectClass(name: string): void {
    this.expandedObjectClasses.update(set => {
      const next = new Set(set);
      if (next.has(name)) { next.delete(name); } else { next.add(name); }
      return next;
    });
  }

  protected isObjectClassExpanded(name: string): boolean {
    return this.expandedObjectClasses().has(name);
  }

  protected toggleGlobalCapabilities(): void {
    this.globalCapabilitiesExpanded.update(v => !v);
  }

  protected toggleCapabilities(versionIndex: number): void {
    if (this.expandedVersions.has(versionIndex)) {
      this.expandedVersions.delete(versionIndex);
    } else {
      this.expandedVersions.add(versionIndex);
    }
  }

  protected isExpanded(versionIndex: number): boolean {
    return this.expandedVersions.has(versionIndex);
  }

  protected filterAiGeneratedTag(tags: string[] | null): string[] {
    if (!tags) return [];
    return tags.filter(tag => {
      const normalized = tag.toLowerCase().replace(/\s+/g, '_');
      return normalized !== 'ai_generated';
    });
  }

  protected filterInstalledCapability(capabilities: string[] | null): string[] {
    if (!capabilities) return [];
    return capabilities.filter(cap => cap !== 'Installed');
  }

  protected hasNonInstalledCapabilities(capabilities: string[] | null): boolean {
    if (!capabilities) return false;
    return capabilities.some(cap => cap !== 'Installed');
  }

  protected setActiveTab(tab: 'main' | 'other'): void {
    this.activeTab.set(tab);
  }

  protected onMethodTypeChange(event: Event): void {
    this.methodTypeFilter.set((event.target as HTMLSelectElement).value);
    this.applyFilters();
  }

  protected toggleMethodDropdown(): void {
    this.methodDropdownOpen.update(v => !v);
  }

  protected selectMethodType(value: string): void {
    this.methodTypeFilter.set(value);
    this.methodDropdownOpen.set(false);
    this.applyFilters();
  }

  protected selectedMethodTypeLabel(): string {
    const current = this.methodTypeFilter();
    if (current === 'all') return 'All';
    return current;
  }

  protected onMethodSearchChange(event: Event): void {
    this.methodSearchQuery.set((event.target as HTMLInputElement).value);
    this.applyFilters();
  }

  protected resetMethodFilter(): void {
    this.methodTypeFilter.set('all');
    this.methodSearchQuery.set('');
  }

  /** True when the app already has at least one integration method (any lifecycle state). */
  protected hasIntegrationMethods(): boolean {
    const methods = this.application()?.integrationMethods;
    return !!methods && methods.length > 0;
  }

  protected navigateToApprove(): void {
    const appId = this.application()?.id;
    if (!appId) return;
    // This tab may still show a session that ended elsewhere; a lost one gets the app-wide dialog.
    this.authService.verifySession().subscribe(() => {
      if (this.authService.sessionLost()) return;
      // The publish form bounces anyone who can't upload to the homepage without a word, so say why here.
      if (!this.authService.canUpload()) {
        if (this.authService.isLoggedIn()) {
          this.toastService.show('Permission Denied', "You don't have permission for this action.", 'warning');
        } else {
          this.toastService.show('Login Required', 'You need to log in to perform this action. Please log in and try again.', 'warning');
        }
        return;
      }
      this.router.navigate(['/approve'], { queryParams: { appId } });
    });
  }

  protected methodRoute(versionId: string, revision: string | null, page: 'details' | 'edit'): string[] {
    return ['/applications', this.application()?.id ?? '', 'integration-method', versionId, revision ?? '', page];
  }

  protected navigateToEdit(versionId: string, revision: string | null): void {
    if (this.application()) {
      this.router.navigate(this.methodRoute(versionId, revision, 'edit'));
    }
  }

  protected navigateToDetails(versionId: string, revision: string | null): void {
    if (this.application()) {
      this.router.navigate(this.methodRoute(versionId, revision, 'details'));
    }
  }

  protected toggleFilterModal(): void {
    this.isFilterModalOpen.update(open => !open);
  }

  protected selectFilterSection(section: string): void {
    this.selectedFilterSection.set(section);
  }

  protected toggleDropdown(filterType: string, event: MouseEvent): void {
    if (this.openDropdown() === filterType) {
      this.closeDropdown();
    } else {
      const target = event.currentTarget as HTMLElement;
      const chip = target.closest('.filter-chip') as HTMLElement | null;

      if (chip) {
        this.activeChipElement = chip;
        this.updateDropdownPosition();
        this.attachScrollListener();
      }
      this.openDropdown.set(filterType);
    }
  }

  protected closeDropdown(): void {
    this.openDropdown.set(null);
    this.dropdownPosition.set(null);
    this.activeChipElement = null;
    this.detachScrollListener();
  }

  private updateDropdownPosition(): void {
    if (!this.activeChipElement) return;
    const rect = this.activeChipElement.getBoundingClientRect();
    const header = document.querySelector('app-page-header');
    const headerBottom = header ? header.getBoundingClientRect().bottom : 0;
    if (rect.top < headerBottom) {
      this.closeDropdown();
      return;
    }
    this.dropdownPosition.set({
      top: rect.bottom + 8,
      left: rect.left
    });
  }

  private attachScrollListener(): void {
    this.detachScrollListener();
    this.scrollListener = () => this.updateDropdownPosition();
    window.addEventListener('scroll', this.scrollListener, true);
  }

  private detachScrollListener(): void {
    if (this.scrollListener) {
      window.removeEventListener('scroll', this.scrollListener, true);
      this.scrollListener = null;
    }
  }

  ngOnDestroy(): void {
    this.detachScrollListener();
  }

  protected previousPage(): void {
    if (this.currentPage() > 0) this.currentPage.update(p => p - 1);
  }

  protected nextPage(): void {
    if (this.currentPage() < this.totalPages() - 1) this.currentPage.update(p => p + 1);
  }

  protected goToPage(page: number): void {
    this.currentPage.set(page);
  }

  protected resetFilters(): void {
    this.filterState.set({ capabilities: [], midpointVersions: [] });
    this.methodTypeFilter.set('all');
    this.methodDropdownOpen.set(false);
    this.versionSearchQuery.set('');
    this.methodSearchQuery.set('');
    this.applyFilters();
  }

  protected onVersionSearchChange(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.versionSearchQuery.set(value);
  }

  protected clearCapabilitiesFilter(): void {
    this.filterState.update(state => ({ ...state, capabilities: [] }));
    this.applyFilters();
    this.closeDropdown();
  }

  protected clearVersionsFilter(): void {
    this.filterState.update(state => ({ ...state, midpointVersions: [] }));
    this.applyFilters();
    this.closeDropdown();
  }

  protected toggleCapabilityFilter(capability: string): void {
    const current = this.filterState().capabilities;
    if (current.includes(capability)) {
      this.filterState.update(state => ({
        ...state,
        capabilities: state.capabilities.filter(c => c !== capability)
      }));
    } else {
      this.filterState.update(state => ({
        ...state,
        capabilities: [...state.capabilities, capability]
      }));
    }
    this.applyFilters();
  }

  protected toggleMidpointVersionFilter(versionId: number): void {
    const current = this.filterState().midpointVersions;
    if (current.includes(versionId)) {
      this.filterState.update(state => ({
        ...state,
        midpointVersions: state.midpointVersions.filter(v => v !== versionId)
      }));
    } else {
      this.filterState.update(state => ({
        ...state,
        midpointVersions: [...state.midpointVersions, versionId]
      }));
    }
    this.applyFilters();
  }

  protected removeCapabilityFilter(capability: string): void {
    this.filterState.update(state => ({
      ...state,
      capabilities: state.capabilities.filter(c => c !== capability)
    }));
    this.applyFilters();
  }

  protected removeMidpointVersionFilter(versionId: number): void {
    this.filterState.update(state => ({
      ...state,
      midpointVersions: state.midpointVersions.filter(v => v !== versionId)
    }));
    this.applyFilters();
  }

  protected readonly allCapabilities = [
    'CREATE',
    'GET',
    'UPDATE',
    'DELETE',
    'TEST',
    'SCRIPT_ON_CONNECTOR',
    'SCRIPT_ON_RESOURCE',
    'AUTHENTICATION',
    'SEARCH',
    'VALIDATE',
    'SYNC',
    'LIVE_SYNC',
    'SCHEMA',
    'DISCOVER_CONFIGURATION',
    'RESOLVE_USERNAME',
    'PARTIAL_SCHEMA',
    'COMPLEX_UPDATE_DELTA',
    'UPDATE_DELTA'
  ];

  protected getMidpointVersionLabel(id: number): string {
    const v = this.midpointVersions().find(v => v.id === id);
    return v ? `${v.version} — ${v.versionName}` : String(id);
  }

  protected isCapabilitySelected(capability: string): boolean {
    return this.filterState().capabilities.includes(capability);
  }

  protected isMidpointVersionSelected(versionId: number): boolean {
    return this.filterState().midpointVersions.includes(versionId);
  }

  protected hasActiveFilters(): boolean {
    const filters = this.filterState();
    return filters.capabilities.length > 0 || filters.midpointVersions.length > 0;
  }

  private applyFilters(): void {
    this.currentPage.set(0);
    const app = this.application();
    if (app && app.integrationMethods) {
      this.groupVersionsByLifecycleState(app.integrationMethods);
    }
    this.persistFilters();
  }

  /** Persist the current filter selection so it survives navigating into an IM's details and back. */
  private persistFilters(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) return;
    const payload = {
      filterState: this.filterState(),
      methodTypeFilter: this.methodTypeFilter(),
      methodSearchQuery: this.methodSearchQuery(),
      versionSearchQuery: this.versionSearchQuery()
    };
    try {
      sessionStorage.setItem(appDetailFilterKey(id), JSON.stringify(payload));
    } catch { /* storage unavailable — ignore */ }
  }

  /** Restore a previously persisted filter selection for this application, if any. */
  private restoreFilters(id: string): void {
    try {
      const raw = sessionStorage.getItem(appDetailFilterKey(id));
      if (!raw) return;
      const saved = JSON.parse(raw);
      if (saved.filterState) this.filterState.set(saved.filterState);
      if (typeof saved.methodTypeFilter === 'string') this.methodTypeFilter.set(saved.methodTypeFilter);
      if (typeof saved.methodSearchQuery === 'string') this.methodSearchQuery.set(saved.methodSearchQuery);
      if (typeof saved.versionSearchQuery === 'string') this.versionSearchQuery.set(saved.versionSearchQuery);
    } catch { /* malformed — ignore */ }
  }

  protected getTotalVersionsCount(): number {
    return this.otherEvolvumVersions().length + this.otherCommunityVersions().length;
  }

  protected formatLifecycleState(state: string | null): string {
    if (!state) return '';

    switch (state) {
      case 'REQUESTED':
        return 'Requested';
      case 'ACTIVE':
        return 'Active';
      case 'WITH_ERROR':
        return 'With error';
      case 'IN_REVIEW':
        return 'In review';
      case 'REVIEWING':
        return 'Under review';
      case 'REJECTED':
        return 'Rejected';
      default:
        return state;
    }
  }

  protected getTimeSinceLastUpdate(lastModified: string | null): string {
    if (!lastModified) return 'Unknown';

    const lastModifiedDate = new Date(lastModified);
    const now = new Date();
    const diffTime = Math.abs(now.getTime() - lastModifiedDate.getTime());
    const diffDays = Math.ceil(diffTime / (1000 * 60 * 60 * 24));
    const diffMonths = Math.floor(diffDays / 30);
    const diffYears = Math.floor(diffDays / 365);

    if (diffYears > 0) {
      return `Updated ${diffYears} year${diffYears > 1 ? 's' : ''} ago`;
    } else if (diffMonths > 0) {
      return `Updated ${diffMonths} month${diffMonths > 1 ? 's' : ''} ago`;
    } else if (diffDays > 0) {
      return `Updated ${diffDays} day${diffDays > 1 ? 's' : ''} ago`;
    } else {
      return 'Updated today';
    }
  }

  /** The application detail lists supported capabilities only; NO and UNKNOWN show on the method's own page. */
  protected supportedObjectCapabilities(version: IntegrationMethod): ObjectClassCapability[] {
    return (version.objectClassCapabilities ?? [])
      .map(o => ({
        objectName: o.objectClass,
        capabilities: o.capabilities.filter(c => c.state === 'YES').map(c => c.name),
        resourceWide: false
      }))
      .filter(o => o.capabilities.length > 0);
  }

  protected formatCapabilityText(text: string): string {
    return formatCapabilityLabel(text);
  }

  protected formatConnectorType(framework: string | null): string {
    if (!framework) return 'Unknown';

    const normalizedFramework = framework.toUpperCase();
    if (normalizedFramework === 'CONNID') {
      return 'Java-based';
    } else if (normalizedFramework === 'SCIM_REST') {
      return 'Low-code';
    }
    return framework;
  }

  // Post-download help modal (where to copy the connectors in midPoint home)
  protected readonly isDownloadInfoOpen = signal<boolean>(false);
  protected readonly isDownloadPreparing = signal<boolean>(false);
  protected readonly downloadInfoFileName = signal<string>('');
  protected readonly downloadInfoFileSize = signal<number | null>(null);

  // Edit application modal (superuser only)
  protected readonly isEditModalOpen = signal<boolean>(false);

  // Manual fill modal (opened from approval-confirm-modal)
  protected readonly manualFillOpen = signal<boolean>(false);
  protected readonly manualFillConnector = signal<ConnectorWithoutDownload | null>(null);
  protected readonly manualFillMethodId = signal<string>('');

  protected openManualFill(connector: ConnectorWithoutDownload): void {
    this.manualFillConnector.set(connector);
    this.manualFillMethodId.set(this.confirmVersion()?.id ?? '');
    this.manualFillOpen.set(true);
  }

  protected closeManualFill(): void {
    this.manualFillOpen.set(false);
    this.manualFillConnector.set(null);
    this.manualFillMethodId.set('');
  }

  protected onManualFillSuccess(): void {
    this.closeManualFill();
    // Refresh the approval modal's connector list directly
    this.approvalConfirmModal?.onManualFillSuccess();
    // Also reload application data for consistency
    const appId = this.application()?.id;
    if (appId) {
      this.loadApplication(appId);
    }
  }

  protected onManualFillCancel(): void {
    this.closeManualFill();
  }

  protected onManualFillError(message: string): void {
    console.error('Manual fill error:', message);
    // Keep the modal open so the user can retry
  }

  protected openEditModal(): void {
    this.isEditModalOpen.set(true);
  }

  protected closeEditModal(): void {
    this.isEditModalOpen.set(false);
  }

  protected onEditSaved(): void {
    this.closeEditModal();
    // Reload application data to reflect changes
    const appId = this.application()?.id;
    if (appId) {
      this.loadApplication(appId);
    }
  }

  /**
   * The bundle is built for one midPoint version, so every connector comes in the version that works
   * with it. The filters narrow the choice; one filtered version the method runs on is taken without asking.
   */
  protected downloadBundle(methodId: string, revision: string | null): void {
    const appId = this.application()?.id ?? '';
    this.downloadPicker.set({ id: methodId, revision: revision ?? '', wantedIds: wantedMidpointVersionIds(appId, this.listState) });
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
    const appId = this.application()?.id;
    if (appId) {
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
      }
      );
    }
  }

  // ==================== Logo Methods ====================

  /**
   * Check if the current application has a logo
   */
  protected hasLogo(): boolean {
    const app = this.application();
    return app ? hasLogoDetail(app) : false;
  }

  /**
   * Get the logo URL for the current application
   */
  protected getLogoUrl(): string {
    const app = this.application();
    return app ? this.applicationService.getLogoUrl(app.id) : '';
  }

  /**
   * Handle logo load error - fallback to letter avatar
   */
  protected onLogoError(): void {
    this.logoLoadError.set(true);
  }

  /**
   * Check if should show letter avatar (no logo or logo failed to load)
   */
  protected shouldShowLetterAvatar(): boolean {
    return !this.hasLogo() || this.logoLoadError();
  }

  protected getAvatarGradient(name: string): string {
    const gradients = [
      'linear-gradient(135deg, #0078d4 0%, #50e6ff 100%)',
      'linear-gradient(135deg, #7c3aed 0%, #c084fc 100%)',
      'linear-gradient(135deg, #0d9488 0%, #5eead4 100%)',
      'linear-gradient(135deg, #ea580c 0%, #fb923c 100%)',
      'linear-gradient(135deg, #be185d 0%, #f472b6 100%)',
    ];
    const index = name.split('').reduce((sum, ch) => sum + ch.charCodeAt(0), 0) % gradients.length;
    return gradients[index];
  }

  private loadApplication(id: string): void {
    this.applicationService.getById(id).subscribe({
      next: (data) => {
        this.application.set(data);
        this.pageTitle.setPageTitle(data.displayName);
        this.groupVersionsByLifecycleState(data.integrationMethods);
        // Start with only the first method card expanded.
        const firstId = this.groupedMethods()[0]?.id;
        this.expandedMethods.set(firstId ? new Set([firstId]) : new Set());
        this.loading.set(false);
      },
      error: (err) => {
        console.error('Error loading application:', err);
        showErrorPage(this.router, err);
      }
    });
  }

  private loadApplicationDownloadsCount(applicationId: string): void {
    this.applicationService.getApplicationDownloadsCount(applicationId).subscribe({
      next: (count) => {
        this.applicationDownloadsCount.set(count);
      },
      error: (err) => {
        console.error('Error loading application downloads count:', err);
      }
    });
  }

  private groupVersionsByLifecycleState(versions: any[] | null): void {
    if (!versions) {
      this.activeEvolvumVersions.set([]);
      this.activeCommunityVersions.set([]);
      this.otherEvolvumVersions.set([]);
      this.otherCommunityVersions.set([]);
      this.allVersions.set([]);
      return;
    }

    // IN_REVIEW, REVIEWING and REJECTED share the same restricted visibility, which is exactly the
    // edit-ownership rule (AuthService.canEdit): only someone who may edit a draft can see it.
    // Published (ACTIVE) revisions are visible to everyone.
    let filteredVersions = versions.filter(version => {
      if (version.lifecycleState !== 'IN_REVIEW'
          && version.lifecycleState !== 'REVIEWING'
          && version.lifecycleState !== 'REJECTED') return true;
      return this.canEdit(version);
    });

    // Apply filters
    const filters = this.filterState();

    if (filters.capabilities.length > 0) {
      filteredVersions = filteredVersions.filter(version =>
        version.capabilities && version.capabilities.some((cap: string) =>
          filters.capabilities.includes(cap)
        )
      );
    }

    // A method runs on a midPoint version when its range covers it and every connector has a version
    // for it; the backend works that out (supportedMidpointVersionIds).
    if (filters.midpointVersions.length > 0) {
      filteredVersions = filteredVersions.filter(method =>
        filters.midpointVersions.some(selectedId => (method.supportedMidpointVersionIds ?? []).includes(selectedId))
      );
    }

    const methodType = this.methodTypeFilter();
    if (methodType !== 'all') {
      filteredVersions = filteredVersions.filter(version =>
        version.integMethodTypes && version.integMethodTypes.includes(methodType)
      );
    }

    const searchQuery = this.methodSearchQuery().toLowerCase().trim();
    if (searchQuery) {
      filteredVersions = filteredVersions.filter(version =>
        version.displayName?.toLowerCase().includes(searchQuery) ||
        version.connectorDisplayName?.toLowerCase().includes(searchQuery) ||
        version.integMethodTypes?.some((t: string) => t.toLowerCase().includes(searchQuery)) ||
        version.description?.toLowerCase().includes(searchQuery)
      );
    }

    // Set all versions (for new unified view)
    this.allVersions.set(filteredVersions);

    const activeEvolveum: any[] = [];
    const activeCommunity: any[] = [];
    const otherEvolveum: any[] = [];
    const otherCommunity: any[] = [];

    filteredVersions.forEach(version => {
      const isEvolveum = version.author && version.author.toLowerCase().includes('evolveum');
      const isActive = version.lifecycleState === 'ACTIVE';

      if (isActive && isEvolveum) {
        activeEvolveum.push(version);
      } else if (isActive && !isEvolveum) {
        activeCommunity.push(version);
      } else if (!isActive && isEvolveum) {
        otherEvolveum.push(version);
      } else {
        otherCommunity.push(version);
      }
    });

    this.activeEvolvumVersions.set(activeEvolveum);
    this.activeCommunityVersions.set(activeCommunity);
    this.otherEvolvumVersions.set(otherEvolveum);
    this.otherCommunityVersions.set(otherCommunity);
  }
}
