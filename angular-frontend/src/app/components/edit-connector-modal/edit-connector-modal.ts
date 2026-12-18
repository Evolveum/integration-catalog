/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import {
  Component, Input, Output, EventEmitter, OnInit,
  signal, computed, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApplicationService } from '../../services/application.service';
import { AuthService, UserRole } from '../../services/auth.service';
import { LicenseTypeService } from '../../services/license-type.service';
import { CapabilityPicker, CapabilityGroup } from '../capability-picker/capability-picker';
import { ImplementationListItem } from '../../models/implementation-list-item.model';
import { Maintainer, maintainerLabel } from '../../models/maintainer.model';
import { MarkdownEditor } from '../markdown-editor/markdown-editor';
import { BackdropCloseDirective } from '../../directives/backdrop-close.directive';
import {
  isClassNameInvalid, isConnectorVersionInvalid, isGitUrlInvalid, isHttpLinkInvalid
} from '../../core/connector-field-rules';

/** Payload sent to updateConnector — also emitted for staging when deferSave is on. */
export interface ConnectorEditPayload {
  displayName: string;
  description: string;
  maintainer: Maintainer;
  license: string | null;
  projectHomepage: string | null;
  supportPortal: string | null;
  gitCloneUrl: string | null;
  buildFramework: string | null;
  pathToProject: string | null;
  className: string | null;
  bundleDisplayName: string | null;
  commitTag: string | null;
  version: string | null;
  /** The version this edit was opened on, so the backend edits that row rather than guessing. */
  baseVersion: string | null;
  connectorCapabilities: { objectClass: string; capabilityNames: string[]; resourceWide: boolean }[];
}

@Component({
  selector: 'app-edit-connector-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, CapabilityPicker, MarkdownEditor, BackdropCloseDirective],
  templateUrl: './edit-connector-modal.html',
  styleUrls: ['./edit-connector-modal.scss']
})
export class EditConnectorModal implements OnInit {
  @Input() methodId = '';
  @Input() revision = '';
  @Input({ required: true }) connector!: ImplementationListItem;
  /** When true, the modal does not persist; it emits the edit for the parent to stage. */
  @Input() deferSave = false;
  @Output() close = new EventEmitter<void>();
  @Output() saved = new EventEmitter<void>();
  @Output() stagedEdit = new EventEmitter<ConnectorEditPayload>();

  protected readonly isSaving = signal<boolean>(false);
  protected readonly saveError = signal<string>('');

  protected readonly basicInfoExpanded = signal<boolean>(true);
  protected readonly devBuildExpanded = signal<boolean>(false);

  // ── Basic information & capabilities ──────────────────────
  protected readonly connectorName = signal<string>('');
  protected readonly connectorVersion = signal<string>('');
  /** The version as loaded, kept while connectorVersion follows what the user types. */
  private loadedVersion = '';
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
  protected readonly connectorLicense = signal<string>('');
  protected readonly isLicenseDropdownOpen = signal<boolean>(false);
  protected readonly connectorDescription = signal<string>('');
  protected readonly connectorBundleName = signal<string>('');
  protected readonly connectorCapabilities = signal<CapabilityGroup[]>([]);
  protected readonly initialCapabilities = signal<CapabilityGroup[]>([]);

  // ── Development & build ───────────────────────────────────
  protected readonly devProjectHomepage = signal<string>('');
  protected readonly devSupportPortal = signal<string>('');
  protected readonly devBuildTool = signal<'maven' | 'gradle' | ''>('');
  protected readonly devGitCloneUrl = signal<string>('');
  protected readonly devCommitTag = signal<string>('');
  protected readonly devProjectFolderPath = signal<string>('');
  protected readonly devClassName = signal<string>('');

  protected isJavaBased = false;
  /**
   * The license and the git clone URL are settled with the bundle's first version and fixed from then
   * on — the backend answers a later change with 409 — so past that point they are shown read-only.
   */
  protected isInitialVersion = true;

  protected readonly licenseTypes = inject(LicenseTypeService);

  // ── Validation ────────────────────────────────────────────
  protected readonly isGitCloneUrlInvalid = computed(() => isGitUrlInvalid(this.devGitCloneUrl()));
  protected readonly isClassNameInvalid = computed(() => isClassNameInvalid(this.devClassName()));
  /** Blank keeps the stored version. */
  protected readonly isConnectorVersionInvalid = computed(() => isConnectorVersionInvalid(this.connectorVersion()));
  protected readonly isProjectHomepageInvalid = computed(() => isHttpLinkInvalid(this.devProjectHomepage()));
  protected readonly isSupportPortalInvalid = computed(() => isHttpLinkInvalid(this.devSupportPortal()));

  protected readonly isValid = computed(() => {
    const base = !!this.connectorName().trim()
      && !!this.connectorMaintainer()
      && !!this.connectorLicense()
      && !this.isConnectorVersionInvalid()
      && !this.isProjectHomepageInvalid()
      && !this.isSupportPortalInvalid();
    if (!base) return false;
    const devOk = !!this.devGitCloneUrl().trim()
      && !!this.devCommitTag().trim()
      && !this.isGitCloneUrlInvalid();
    // Class name is optional; when given it still has to be a well-formed Java class name.
    const javaOk = !this.isJavaBased
      || (!!this.devBuildTool() && !this.isClassNameInvalid());
    return devOk && javaOk;
  });

  constructor(
    private appService: ApplicationService,
    private authService: AuthService
  ) {}

  ngOnInit(): void {
    const c = this.connector;
    this.isJavaBased = c.bundleFramework === 'JAVA_BASED';
    this.isInitialVersion = c.initialVersion;

    this.connectorName.set(c.connectorDisplayName || c.name || '');
    this.connectorVersion.set(c.version ?? '');
    this.loadedVersion = c.version ?? '';
    this.connectorMaintainer.set(c.maintainer ?? null);
    this.connectorLicense.set(c.licenseType ?? '');
    this.connectorDescription.set(c.implementationDescription ?? '');
    // The "connector bundle name" field is the bundle's label (connector_bundle.display_name);
    // connector_bundle.bundle_name is the technical identity and is never shown or edited here.
    this.connectorBundleName.set(c.bundleDisplayName ?? '');

    this.devProjectHomepage.set(c.projectHomepage ?? '');
    this.devSupportPortal.set(c.ticketingLink ?? '');
    this.devGitCloneUrl.set(c.gitCloneUrl ?? '');
    this.devCommitTag.set(c.commitTag ?? '');
    this.devProjectFolderPath.set(c.pathToProjectDirectory ?? '');
    this.devClassName.set(c.className ?? '');
    const bf = (c.buildFramework ?? '').toLowerCase();
    this.devBuildTool.set(bf === 'maven' || bf === 'gradle' ? bf as 'maven' | 'gradle' : '');

    const caps: CapabilityGroup[] = (c.objectClassCapabilities ?? []).map(oc => ({
      objectClass: oc.objectName,
      capabilityNames: oc.capabilities ?? [],
      resourceWide: oc.resourceWide
    }));
    this.initialCapabilities.set(caps);
    this.connectorCapabilities.set(caps);

    this.connectorMaintainer.set(c.maintainer ?? this.authService.defaultMaintainer());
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

  // ── Maintainer combobox ───────────────────────────────────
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

  // ── License combobox ──────────────────────────────────────
  protected fmtLicense(key: string): string {
    return this.licenseTypes.label(key);
  }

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

  // ── Save ──────────────────────────────────────────────────
  protected save(): void {
    const connectorId = this.connector.connectorId;
    if (connectorId == null) {
      this.saveError.set('This connector cannot be edited (missing identifier).');
      return;
    }
    this.saveError.set('');

    const payload: ConnectorEditPayload = {
      displayName: this.connectorName(),
      description: this.connectorDescription(),
      maintainer: this.connectorMaintainer()!,
      license: this.connectorLicense() || null,
      projectHomepage: this.devProjectHomepage().trim() || null,
      supportPortal: this.devSupportPortal().trim() || null,
      gitCloneUrl: this.devGitCloneUrl().trim() || null,
      buildFramework: this.devBuildTool() ? this.devBuildTool().toUpperCase() : null,
      pathToProject: this.devProjectFolderPath() || null,
      className: this.devClassName().trim() || null,
      bundleDisplayName: this.connectorBundleName() || null,
      commitTag: this.devCommitTag() || null,
      version: this.connectorVersion().trim() || null,
      baseVersion: this.loadedVersion.trim() || null,
      connectorCapabilities: this.connectorCapabilities().map(g => ({
        objectClass: g.objectClass,
        capabilityNames: g.capabilityNames,
        resourceWide: g.resourceWide
      }))
    };

    // Deferred: hand the edit to the parent to stage; nothing is persisted here.
    if (this.deferSave) {
      this.stagedEdit.emit(payload);
      return;
    }

    this.isSaving.set(true);
    this.appService.updateConnector(this.methodId, this.revision, connectorId, payload)
      .subscribe({
        next: () => { this.isSaving.set(false); this.saved.emit(); },
        error: err => {
          this.isSaving.set(false);
          console.error('Update connector failed', err);
          this.saveError.set(
            err?.error?.message || err?.message || 'Failed to save changes. Please try again.'
          );
        }
      });
  }
}
