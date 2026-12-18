/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { Component, Input, Output, EventEmitter, OnChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApplicationService, ConnectorWithoutDownload } from '../../services/application.service';
import { isClassNameInvalid, isConnectorVersionInvalid, isHttpLinkInvalid } from '../../core/connector-field-rules';

/**
 * Standalone popup modal for manually filling in connector build information.
 * The parent passes the connector data and listens for submit/cancel events.
 * This component calls verify + continue sequentially via the API.
 */
@Component({
  selector: 'app-manual-fill-modal',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './manual-fill-modal.html',
  styleUrls: ['./manual-fill-modal.scss']
})
export class ManualFillModal implements OnChanges {
  @Input({ required: true }) connector!: ConnectorWithoutDownload;
  @Input() methodId = '';

  /** Emitted when the form is submitted successfully (verify + complete succeeded). */
  @Output() submit = new EventEmitter<void>();
  /** Emitted when the user clicks Cancel. */
  @Output() cancel = new EventEmitter<void>();
  /** Emitted when the submit fails with an error message. */
  @Output() error = new EventEmitter<string>();

  // Form fields
  bundleName = '';
  version = '';
  downloadLink = '';
  className = '';
  /** The connector has no artifact to download: the download link is neither needed nor sent. */
  artifactUrlless = false;

  // UI state
  submitting = false;
  errorMessage: string | null = null;
  /** True if an error occurred during submission - prevents submit event from firing. */
  private hadError = false;

  constructor(private applicationService: ApplicationService) {}

  ngOnChanges(): void {
    // Pre-populate form when connector input changes (Inputs are not set in constructor).
    // Only populate empty fields - don't overwrite user-entered values on re-renders.
    // The bundle name is left for the user to type: it is the build's identity, and a prefilled
    // existing name would merge this connector into that bundle.
    if (this.connector) {
      if (!this.version) {
        this.version = this.connector.version || '';
      }
      if (!this.className) {
        this.className = this.connector.className || '';
      }
    }
  }

  /** Submit the form: calls verify then complete sequentially. */
  onSubmit(): void {
    // The download link is what this dialog exists to supply: it becomes the artifact URL whose
    // absence is what reported the connector as missing its build information.
    if (!this.bundleName || !this.version || !this.className) {
      this.errorMessage = 'Bundle name, version, class name and download link are required.';
      return;
    }
    if (!this.artifactUrlless && !this.downloadLink.trim()) {
      this.errorMessage = 'Download link is required unless the connector is without an artifact URL.';
      return;
    }
    // The same formats the backend holds these to.
    if (isConnectorVersionInvalid(this.version)) {
      this.errorMessage = 'The version must start with a number, e.g. 1.0.0, without spaces.';
      return;
    }
    if (isClassNameInvalid(this.className)) {
      this.errorMessage = 'The class name must be a full Java class name, e.g. com.example.MyConnector.';
      return;
    }
    if (!this.artifactUrlless && isHttpLinkInvalid(this.downloadLink)) {
      this.errorMessage = 'The download link must start with https:// (or http://).';
      return;
    }

    this.submitting = true;
    this.errorMessage = null;
    this.hadError = false;

    const verifyPayload = {
      bundleName: this.bundleName.trim(),
      version: this.version.trim(),
      className: this.className.trim(),
      integrationMethodRevision: this.connector.integrationMethodRevision,
      connectorVersionId: this.connector.connectorVersionId,
      connectorVersionRevision: this.connector.connectorVersionRevision
    };

    // Step 1: verify
    this.applicationService.verifyBundle(this.methodId, verifyPayload).subscribe({
      next: (result) => {
        // Step 2: continue
        this.applicationService.continueBuild(this.methodId, {
          connectorBundle: this.bundleName.trim(),
          connectorVersion: this.version.trim(),
          integrationMethodRevision: this.connector.integrationMethodRevision,
          publishTime: null,
          downloadLink: this.artifactUrlless ? null : this.downloadLink.trim() || null,
          connectorClass: this.className.trim(),
          capability: null,
          connectorVersionId: this.connector.connectorVersionId,
          connectorVersionRevision: this.connector.connectorVersionRevision,
          artifactUrlless: this.artifactUrlless
        }).subscribe({
          next: () => {
            // Only emit submit if no error occurred
            if (!this.hadError) {
              this.submit.emit();
            }
          },
          error: (err) => {
            console.error('Failed to complete build', err);
            this.hadError = true;
            this.submitting = false;
            try {
              const message = err.error?.detail || err.error?.message || err.message || 'Failed to complete build.';
              this.errorMessage = String(message);
              this.error.emit(this.errorMessage);
            } catch {
              this.errorMessage = 'Failed to complete build.';
              this.error.emit(this.errorMessage);
            }
            // Do NOT emit submit - keep modal open
          }
        });
      },
      error: (err) => {
        console.error('Failed to verify bundle', err);
        this.hadError = true;
        this.submitting = false;
        try {
          // 409 = the catalog already holds this bundle version with this connector class.
          const message = err.status === 409
            ? `A connector with bundle name "${this.bundleName}" and class name "${this.className}" `
              + `already exists in version ${this.version}.`
            : err.error?.detail || err.error?.message || err.message || 'Verification failed.';
          this.errorMessage = String(message);
          this.error.emit(this.errorMessage);
        } catch {
          this.errorMessage = 'Verification failed.';
          this.error.emit(this.errorMessage);
        }
        // Do NOT emit submit - keep modal open
      }
    });
  }

  onCancel(): void {
    this.cancel.emit();
  }
}
