/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

import { Component, EventEmitter, Input, OnInit, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ApplicationService } from '../../services/application.service';
import { MidpointVersion } from '../../models/application-detail.model';

/**
 * Asks which midPoint version a method's bundle is downloaded for, as each connector comes in the
 * version that works with it. Lists only the midPoint versions the method runs on, the current one
 * preselected. A method that runs on none is downloaded as before: {@code chosen} emits null at once.
 * When the user's filter already narrowed the midPoint versions, only those are offered, and when just
 * one of them is left it is downloaded without asking.
 */
@Component({
  selector: 'app-download-midpoint-modal',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './download-midpoint-modal.html',
  styleUrls: ['./download-midpoint-modal.scss']
})
export class DownloadMidpointModal implements OnInit {
  private readonly applicationService = inject(ApplicationService);

  @Input({ required: true }) methodId!: string;
  @Input({ required: true }) revision!: string;
  /** The midPoint versions the user's filter kept; empty = no filter. */
  @Input() wantedIds: number[] = [];
  @Output() chosen = new EventEmitter<number | null>();
  @Output() closed = new EventEmitter<void>();

  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  /** Newest first. */
  protected readonly options = signal<MidpointVersion[]>([]);
  protected readonly selectedId = signal<number | null>(null);
  protected readonly canDownload = computed(() => !this.loading() && this.selectedId() !== null);

  ngOnInit(): void {
    forkJoin([
      this.applicationService.getMidpointVersions(),
      this.applicationService.getSupportedMidpointVersions(this.methodId, this.revision)
    ]).subscribe({
      next: ([versions, supportedIds]) => {
        const supported = versions.filter(v => supportedIds.includes(v.id)).sort((a, b) => b.id - a.id);
        if (supported.length === 0) {
          this.chosen.emit(null);
          return;
        }
        // A filter the method runs on none of narrows nothing: offer everything it runs on.
        const wanted = supported.filter(v => this.wantedIds.includes(v.id));
        const options = wanted.length > 0 ? wanted : supported;
        if (wanted.length === 1) {
          this.chosen.emit(wanted[0].id);
          return;
        }
        this.options.set(options);
        this.selectedId.set((options.find(v => v.isCurrent) ?? options[0]).id);
        this.loading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.loading.set(false);
      }
    });
  }

  protected onDownload(): void {
    if (this.canDownload()) {
      this.chosen.emit(this.selectedId());
    }
  }
}
