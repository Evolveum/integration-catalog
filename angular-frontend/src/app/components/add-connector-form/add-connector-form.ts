/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import {
  Component, Input, Output, EventEmitter, OnInit,
  signal, computed, input, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApplicationService } from '../../services/application.service';
import { AuthService, UserRole } from '../../services/auth.service';
import { LicenseTypeService } from '../../services/license-type.service';
import { CapabilityPicker, CapabilityGroup } from '../capability-picker/capability-picker';
import { PageHeader } from '../page-header/page-header';
import { DownloadInfoModal } from '../download-info-modal/download-info-modal';
import { COMMIT_HELP_STEPS, COMMIT_HELP_TITLE } from '../download-info-modal/commit-help';
import { CatalogConnector } from '../../models/catalog-connector.model';
import { ConnectorTag, isObsoleteConnector } from '../../models/connector-tag.model';
import { Maintainer, maintainerLabel } from '../../models/maintainer.model';
import { MarkdownEditor } from '../markdown-editor/markdown-editor';
import { MarkdownPipe } from '../../core/markdown.pipe';
import { connectorFitsMidpointRange, midpointRangesOverlap } from '../../core/midpoint-range';
import { MidpointVersion } from '../../models/application-detail.model';
import { BackdropCloseDirective } from '../../directives/backdrop-close.directive';
import { NewTabRouteDirective } from '../../directives/new-tab-route.directive';

type Step = 1 | 2;

/** The exact payload sent to the add-connector endpoint. */
export interface AddConnectorPayload {
  existingConnectorId: number | null;
  displayName: string;
  description: string;
  maintainer: Maintainer;
  framework: string;
  license: string | null;
  projectHomepage: string | null;
  gitCloneUrl: string | null;
  buildFramework: string | null;
  pathToProject: string | null;
  className: string | null;
  bundleDisplayName: string | null;
  version: string | null;
  commitTag: string | null;
  midpointMinVersion: number | null;
  midpointMaxVersion: number | null;
  connectorVersionFrom: string | null;
  connectorVersionTo: string | null;
  // connector_version.midpoint_maxversion of a new connector (null = no limit); it starts at the current midPoint
  connectorMidpointMaxVersion: number | null;
  connectorCapabilities: { objectClass: string; capabilityNames: string[]; resourceWide: boolean }[];
}

/** A connector held in the parent form (not yet persisted) until the user saves a new version. */
export interface StagedConnector {
  payload: AddConnectorPayload;
  displayName: string;
  version: string;
  description: string;
  maintainer: Maintainer;
  license: string | null;
  tags: ConnectorTag[]; // of the picked catalog connector; empty for a new one
}

@Component({
  selector: 'app-add-connector-form',
  standalone: true,
  imports: [CommonModule, FormsModule, CapabilityPicker, PageHeader, DownloadInfoModal, MarkdownEditor, MarkdownPipe, BackdropCloseDirective,
    NewTabRouteDirective],
  templateUrl: './add-connector-form.html',
  styleUrls: ['./add-connector-form.scss']
})
export class AddConnectorForm implements OnInit {
  @Input() appId = '';
  @Input() versionId = '';
  @Input() revision = '';
  @Input() appName = '';
  @Input() appHasLogo = false;
  @Input() logoUrl = '';
  /** When true, saving the form does not persist anything; it stages the connector back to the parent. */
  @Input() deferSave = false;
  /** Connectors the method already has; the catalog picker hides them. */
  readonly excludedConnectorIds = input<number[]>([]);
  /** The method's midPoint range as the edit form has it: a picked connector needs a version for it. */
  readonly methodMidpointMin = input<number | null>(null);
  readonly methodMidpointMax = input<number | null>(null);
  /** Every midPoint version, oldest first. */
  readonly midpointVersions = input<MidpointVersion[]>([]);
  @Output() close = new EventEmitter<void>();
  @Output() saved = new EventEmitter<string>();
  @Output() staged = new EventEmitter<StagedConnector>();

  protected readonly step = signal<Step>(1);
  protected readonly isSaving = signal<boolean>(false);
  protected readonly saveError = signal<string>('');
  protected readonly logoLoadError = signal<boolean>(false);

  // ── Step 1: Connector type ────────────────────────────────
  protected readonly connectorType = signal<string>('java-based');

  // Catalog modal
  protected readonly showCatalogModal = signal<boolean>(false);
  protected readonly catalogConnectors = signal<CatalogConnector[]>([]);
  protected readonly isCatalogLoading = signal<boolean>(false);
  protected readonly catalogSearch = signal<string>('');
  // True when the connector search box holds a single character: prompt for at least 2.
  protected readonly catalogSearchTooShort = computed(() => this.catalogSearch().trim().length === 1);
  protected readonly pendingCatalogConnector = signal<CatalogConnector | null>(null);
  protected readonly selectedCatalogConnector = signal<CatalogConnector | null>(null);
  protected readonly isObsoleteConnector = isObsoleteConnector;

  private readonly matchedCatalogConnectors = computed(() => {
    const q = this.catalogSearch().toLowerCase().trim();
    const excluded = new Set(this.excludedConnectorIds());
    const all = this.catalogConnectors().filter(c => !excluded.has(c.connectorId));
    // Only start filtering once at least 2 characters are typed.
    return q.length < 2
      ? all
      : all.filter(c =>
          c.displayName.toLowerCase().includes(q) ||
          (c.bundleDisplayName ?? '').toLowerCase().includes(q)
        );
  });
  // The list is always capped at 10 entries; the modal tells the user how many more matched.
  protected readonly filteredCatalogConnectors = computed(() => this.matchedCatalogConnectors().slice(0, 10));
  protected readonly catalogMatchCount = computed(() => this.matchedCatalogConnectors().length);

  // ── Step 2: Connector details ─────────────────────────────
  protected readonly basicInfoExpanded = signal<boolean>(true);
  protected readonly devBuildExpanded = signal<boolean>(true);

  protected readonly connectorName = signal<string>('');
  // New connectors are always versioned 1.0.0 (field is read-only); existing catalog connectors overwrite this.
  protected readonly connectorVersion = signal<string>('1.0.0');
  protected readonly connectorMaintainer = signal<Maintainer | null>(null);
  protected readonly maintainerOptions = signal<Maintainer[]>([]);
  protected readonly maintainerSearch = signal<string>('');
  protected readonly isMaintainerDropdownOpen = signal<boolean>(false);
  protected readonly filteredMaintainerOptions = computed(() => {
    const search = this.maintainerSearch().toLowerCase().trim();
    const options = this.maintainerOptions();
    if (!search) return options;
    return options.filter(o => maintainerLabel(o).toLowerCase().includes(search));
  });
  /** What the combobox input shows: the search being typed, or the chosen maintainer. */
  protected readonly maintainerText = computed(() =>
    this.isMaintainerDropdownOpen()
      ? this.maintainerSearch()
      : maintainerLabel(this.connectorMaintainer()));
  protected readonly connectorLicense = signal<string>('EUPL');
  protected readonly isLicenseDropdownOpen = signal<boolean>(false);
  protected readonly connectorDescription = signal<string>('');
  protected readonly connectorCapabilities = signal<CapabilityGroup[]>([]);
  protected readonly initialCapabilities = signal<CapabilityGroup[]>([]);

  protected readonly devProjectHomepage = signal<string>('');
  protected readonly devSupportPortal = signal<string>('');
  protected readonly devBuildTool = signal<'maven' | 'gradle' | ''>('');
  protected readonly devGitCloneUrl = signal<string>('');
  protected readonly devCommitTag = signal<string>('');
  protected readonly devProjectFolderPath = signal<string>('');
  protected readonly devClassName = signal<string>('');
  protected readonly isCommitHelpOpen = signal<boolean>(false);
  protected readonly commitHelpTitle = COMMIT_HELP_TITLE;
  protected readonly commitHelpSteps = COMMIT_HELP_STEPS;

  protected readonly licenseTypes = inject(LicenseTypeService);

  // ── Computed helpers ──────────────────────────────────────
  protected get isExistingConnector(): boolean {
    return !!this.selectedCatalogConnector();
  }

  protected get isJavaBasedConnector(): boolean {
    if (this.isExistingConnector) {
      return this.selectedCatalogConnector()?.bundleFramework === 'JAVA_BASED';
    }
    return this.connectorType() === 'java-based';
  }

  protected readonly isGitCloneUrlInvalid = computed(() => {
    const url = this.devGitCloneUrl();
    return !!url && !url.trim().endsWith('.git');
  });

  protected readonly isClassNameInvalid = computed(() => {
    const name = this.devClassName().trim();
    if (!name) return false;
    return name.includes('/') || name.includes('\\') || name.includes(' ') || !name.includes('.');
  });

  // ── A new connector's own midPoint range ──────────────────
  /** The midPoint version marked current: where a new connector's range starts, fixed. */
  protected readonly currentMidpointVersion = computed(() => this.midpointVersions().find(v => v.isCurrent) ?? null);
  /** The end of a new connector's range; null = no limit. */
  protected readonly connectorMidpointMaxVersionId = signal<number | null>(null);
  /** The current midPoint version and the newer ones, newest first: the only ends the range can have. */
  protected readonly connectorMidpointMaxOptions = computed(() => {
    const current = this.currentMidpointVersion();
    return [...this.midpointVersions()].reverse().filter(v => !current || v.id >= current.id);
  });
  /** A new connector starts at the current midPoint version, so the method has to support some version from there on. */
  protected readonly isNewConnectorOutsideMidpointRange = computed(() => !this.selectedCatalogConnector()
    && this.methodMidpointMin() !== null
    && !midpointRangesOverlap(this.methodMidpointMin(), this.methodMidpointMax(),
      this.currentMidpointVersion()?.id ?? null, this.connectorMidpointMaxVersionId()));

  protected readonly isStep2Valid = computed(() => {
    if (this.selectedCatalogConnector()) return true;
    if (this.isNewConnectorOutsideMidpointRange()) return false;
    const base = !!this.connectorName().trim()
      && !!this.connectorVersion().trim()
      && !!this.connectorMaintainer()
      && !!this.connectorLicense();
    if (!base) return false;
    const devOk = !!this.devGitCloneUrl().trim()
      && !!this.devCommitTag().trim()
      && !this.isGitCloneUrlInvalid();
    // Class name is optional; when given it still has to be a well-formed Java class name.
    const javaOk = !this.isJavaBasedConnector
      || (!!this.devBuildTool() && !this.isClassNameInvalid());
    return devOk && javaOk;
  });

  constructor(
    private appService: ApplicationService,
    private authService: AuthService,
    private router: Router
  ) {}

  ngOnInit(): void {
    this.connectorMaintainer.set(this.authService.defaultMaintainer());
    this.initMaintainerOptions();
  }

  private initMaintainerOptions(): void {
    if (this.authService.currentRole() === UserRole.Superuser) {
      this.authService.getAllMaintainers().subscribe({
        next: (all) => this.maintainerOptions.set(all),
        // An unreachable directory leaves the superuser their own options rather than none.
        error: () => this.maintainerOptions.set(this.authService.maintainerOptions())
      });
    } else {
      this.maintainerOptions.set(this.authService.maintainerOptions());
    }
  }

  protected onMaintainerInput(event: Event): void {
    this.maintainerSearch.set((event.target as HTMLInputElement).value);
    this.isMaintainerDropdownOpen.set(true);
  }

  protected onMaintainerFocus(): void {
    this.maintainerSearch.set('');
    this.isMaintainerDropdownOpen.set(true);
  }

  protected onMaintainerBlur(): void {
    setTimeout(() => this.isMaintainerDropdownOpen.set(false), 150);
  }

  protected selectMaintainerOption(option: Maintainer): void {
    this.connectorMaintainer.set(option);
    this.maintainerSearch.set('');
    this.isMaintainerDropdownOpen.set(false);
  }

  protected maintainerOptionLabel(option: Maintainer): string {
    return this.authService.maintainerOptionLabel(option);
  }

  protected isMaintainerSelected(option: Maintainer): boolean {
    return this.authService.isSameMaintainer(option, this.connectorMaintainer());
  }

  protected fmtLicense(key: string): string {
    return this.licenseTypes.label(key);
  }

  protected showLogo(): boolean {
    return this.appHasLogo && !this.logoLoadError();
  }

  protected onLogoError(): void {
    this.logoLoadError.set(true);
  }

  // ── Step 1 actions ────────────────────────────────────────
  protected selectConnectorType(type: string): void {
    const wasExisting = this.selectedCatalogConnector() !== null;
    const typeChanged = this.connectorType() !== type;
    this.connectorType.set(type);
    this.selectedCatalogConnector.set(null);
    // Switching connector option must start from a clean custom form (no stale prefill).
    if (wasExisting || typeChanged) {
      this.resetConnectorFields();
    }
  }

  protected openCatalogModal(): void {
    this.pendingCatalogConnector.set(this.selectedCatalogConnector());
    this.catalogSearch.set('');
    this.showCatalogModal.set(true);
    if (this.catalogConnectors().length === 0) {
      this.isCatalogLoading.set(true);
      this.appService.getCatalogConnectors().subscribe({
        next: c => { this.catalogConnectors.set(c); this.isCatalogLoading.set(false); },
        error: () => this.isCatalogLoading.set(false)
      });
    }
  }

  /** Whether one of the connector's versions works with a midPoint version the method supports. */
  protected fitsMethodMidpoint(c: CatalogConnector): boolean {
    return connectorFitsMidpointRange(this.methodMidpointMin(), this.methodMidpointMax(), c.versionMidpointRanges);
  }

  protected closeCatalogModal(): void {
    this.showCatalogModal.set(false);
  }

  protected confirmCatalogSelection(): void {
    const c = this.pendingCatalogConnector();
    if (!c || !this.fitsMethodMidpoint(c)) return;
    this.selectedCatalogConnector.set(c);
    // Clear any prior selection's prefill before applying the newly chosen connector.
    this.resetConnectorFields();
    this.populateFromCatalogConnector(c);
    this.showCatalogModal.set(false);
    this.step.set(2);
  }

  /** Reset every connector-detail field to its default (used when the selection changes). */
  private resetConnectorFields(): void {
    this.connectorName.set('');
    this.connectorVersion.set('1.0.0');
    this.connectorMaintainer.set(this.authService.defaultMaintainer());
    this.maintainerSearch.set('');
    this.isMaintainerDropdownOpen.set(false);
    this.connectorLicense.set('EUPL');
    this.isLicenseDropdownOpen.set(false);
    this.connectorDescription.set('');
    this.connectorCapabilities.set([]);
    this.initialCapabilities.set([]);
    this.devProjectHomepage.set('');
    this.devSupportPortal.set('');
    this.devBuildTool.set('');
    this.devGitCloneUrl.set('');
    this.devCommitTag.set('');
    this.devProjectFolderPath.set('');
    this.devClassName.set('');
  }

  private populateFromCatalogConnector(c: CatalogConnector): void {
    this.connectorName.set(c.displayName ?? '');
    this.connectorVersion.set(c.version ?? '');
    this.connectorMaintainer.set(c.maintainer ?? this.authService.defaultMaintainer());
    this.connectorLicense.set(c.licenseType ?? '');
    this.connectorDescription.set(c.description ?? '');
    const caps: CapabilityGroup[] = (c.objectClassCapabilities ?? []).map(oc => ({
      objectClass: oc.objectName,
      capabilityNames: oc.capabilities ?? [],
      resourceWide: oc.resourceWide
    }));
    this.connectorCapabilities.set(caps);
    this.initialCapabilities.set(caps);
    this.devProjectHomepage.set(c.projectHomepage ?? '');
    this.devSupportPortal.set(c.ticketingLink ?? '');
    this.devCommitTag.set(c.commitTag ?? '');
    this.devGitCloneUrl.set(c.gitCloneUrl ?? '');
    this.devProjectFolderPath.set(c.pathToProject ?? '');
    this.devCommitTag.set(c.commitTag ?? '');
    this.devClassName.set(c.className ?? '');
    const bf = (c.buildFramework ?? '').toLowerCase();
    this.devBuildTool.set(bf === 'maven' || bf === 'gradle' ? bf as 'maven' | 'gradle' : '');
  }

  // ── Step 2 actions ────────────────────────────────────────
  protected onLicenseBlur(): void {
    setTimeout(() => this.isLicenseDropdownOpen.set(false), 150);
  }

  protected selectLicenseOption(opt: string): void {
    this.connectorLicense.set(opt);
    this.isLicenseDropdownOpen.set(false);
  }

  protected onCapabilitiesChange(caps: CapabilityGroup[]): void {
    this.connectorCapabilities.set(caps);
  }

  // ── Navigation ────────────────────────────────────────────
  protected goToCatalog(): void {
    this.router.navigate(['/applications']);
  }

  protected goToApp(): void {
    this.router.navigate(['/applications', this.appId]);
  }

  protected back(): void {
    const s = this.step();
    if (s > 1) this.step.set((s - 1) as Step);
    else this.close.emit();
  }

  // ── Save ──────────────────────────────────────────────────
  protected save(): void {
    this.isSaving.set(true);
    this.saveError.set('');
    const cc = this.selectedCatalogConnector();
    const payload: AddConnectorPayload = {
      // The connector's own id: cc.id is its bundle's, which a bundle's other connectors share.
      existingConnectorId: cc ? cc.connectorId : null,
      displayName: this.connectorName(),
      description: this.connectorDescription(),
      maintainer: this.connectorMaintainer()!,
      framework: this.isJavaBasedConnector ? 'JAVA_BASED' : 'LOW_CODE',
      license: this.connectorLicense() || null,
      projectHomepage: this.devProjectHomepage() || null,
      gitCloneUrl: this.devGitCloneUrl() || null,
      buildFramework: this.devBuildTool() ? this.devBuildTool().toUpperCase() : null,
      pathToProject: this.devProjectFolderPath() || null,
      className: this.devClassName() || null,
      // The form no longer asks for a bundle display name; the backend leaves it unset.
      bundleDisplayName: null,
      version: this.connectorVersion() || null,
      commitTag: this.devCommitTag() || null,
      // midPoint range is set on the edit form; connector range via the "Set up compatibility" modal.
      // Backend leaves the method's midPoint version untouched when these are null, and defaults the
      // connector min version to the connector revision (or 1.0.0).
      midpointMinVersion: null,
      midpointMaxVersion: null,
      connectorVersionFrom: null,
      connectorVersionTo: null,
      connectorMidpointMaxVersion: cc ? null : this.connectorMidpointMaxVersionId(),
      connectorCapabilities: this.connectorCapabilities().map(g => ({
        objectClass: g.objectClass,
        capabilityNames: g.capabilityNames,
        resourceWide: g.resourceWide
      }))
    };

    if (this.deferSave) {
      // Adding a connector to a published version must not persist anything yet. Hand the payload back
      // to the parent so it can stage the connector and only commit it when saving a new version.
      this.isSaving.set(false);
      this.staged.emit({
        payload,
        displayName: cc ? cc.displayName : this.connectorName(),
        version: payload.version ?? '',
        description: payload.description ?? '',
        maintainer: payload.maintainer,
        license: payload.license,
        tags: cc?.tags ?? []
      });
      return;
    }

    this.appService.addConnectorToIntegrationMethod(this.versionId, this.revision, payload).subscribe({
      next: (savedRevision) => { this.isSaving.set(false); this.saved.emit(savedRevision); },
      error: err => {
        this.isSaving.set(false);
        console.error('Add connector failed', err);
        this.saveError.set(
          err?.error?.message || err?.message || 'Failed to add connector. Please try again.'
        );
      }
    });
  }
}
