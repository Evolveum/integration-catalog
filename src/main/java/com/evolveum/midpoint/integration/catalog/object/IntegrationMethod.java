/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.object;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "integration_method")
@IdClass(IntegrationMethodId.class)
@Getter @Setter
@Accessors(chain = true)
public class IntegrationMethod implements SetOwnership, GetOwnershipOneMaintainer, Persistable<UUID> {

    @Id
    private UUID id;

    @Id
    private String revision;

    /**
     * Whether {@code save()} inserts or merges: the key is composite and its id is assigned rather
     * than generated, so Spring Data cannot tell a fresh revision from a loaded one and would merge
     * every time, costing a SELECT per save. Lombok's getter is the {@link Persistable#isNew()} the
     * class implements.
     */
    @Transient
    @Setter(AccessLevel.NONE)
    private boolean isNew = true;

    @PrePersist
    void assignDefaults() {
        // A new revision of an existing method keeps that method's id (set explicitly);
        // a genuinely new method has no id yet, so we generate one here.
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        // Default the creation time for genuinely new methods, but let a forked
        // revision inherit its source's created_at (set explicitly) so the method
        // keeps its original position when ordered by created_at.
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @ManyToOne
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @ManyToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
            name = "int_method_int_method_type",
            joinColumns = {
                    @JoinColumn(name = "integration_method_id", referencedColumnName = "id"),
                    @JoinColumn(name = "integration_method_revision", referencedColumnName = "revision")
            },
            inverseJoinColumns = @JoinColumn(name = "integration_method_type_id", referencedColumnName = "id")
    )
    private List<IntegrationMethodType> integMethodTypes = new ArrayList<>();

    @Column(name = "display_name")
    private String displayName;

    private String description;

    /**
     * Longest limitations text the API and the form accept. The column takes 1000, so the limit can
     * be relaxed without a schema change and a stored value is never truncated by tightening it.
     */
    public static final int LIMITATIONS_MAX = 500;

    /** The length of the description column. */
    public static final int DESCRIPTION_MAX = 350;

    /** Longest application version text, the length of the app_minversion / app_maxversion columns. */
    public static final int APP_VERSION_MAX = 64;

    /** What the method cannot do, stated by its author; the column takes more than the API accepts. */
    @Column(length = 1000)
    private String limitations;

    @Column(columnDefinition = "TEXT")
    private String tutorial;

    @Column(name = "file_path")
    private String filePath;

    @Column(name = "midpoint_minversion")
    private Integer midpointMinVersionId;

    @Column(name = "midpoint_maxversion")
    private Integer midpointMaxVersionId;

    @Enumerated(EnumType.STRING)
    @JdbcType(value = PostgreSQLEnumJdbcType.class)
    @Column(name = "lifecycle_state", columnDefinition = "LifecycleType", nullable = false)
    private LifecycleType lifecycleState;

    @OneToOne
    @JoinColumn(name = "author")
    private Author author;

    @OneToOne
    @JoinColumn(name = "maintainer")
    private Maintainer maintainer;

    // Not @CreationTimestamp: a forked revision inherits its source's created_at
    // (see assignDefaults / createDraft) so a method keeps its original ordering.
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updated;

    /** Lowest application version of the supported range, free text; null = not stated. */
    @Column(name = "app_minversion", length = APP_VERSION_MAX)
    private String appMinVersion;

    /** Highest application version of the supported range, free text; null = no upper bound. */
    @Column(name = "app_maxversion", length = APP_VERSION_MAX)
    private String appMaxVersion;

    /**
     * Username of the reviewer: set when a review is started (REVIEWING) and kept when the
     * revision is approved or rejected. Requires the reviewed_by column
     * (see config/sql/add_reviewing_state.sql for existing databases).
     */
    @Column(name = "reviewed_by")
    private String reviewedBy;

    /** Support portal work package for this revision; null when none was opened. Not inherited by a fork. */
    @Column(name = "support_ticket_id")
    private Integer supportTicketId;

    @OneToMany(mappedBy = "integrationMethod", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<IntegrationMethodCapability> capabilities = new ArrayList<>();

    @OneToMany(mappedBy = "integrationMethod", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<IntegrationMethodConnector> connectors = new ArrayList<>();

    /** The connectors this revision links to; they hold its support tier. */
    public List<Connector> linkedConnectors() {
        return connectors.stream()
                .map(IntegrationMethodConnector::getConnector)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** The tier of the most recently updated tiered connector; null = not tiered or no connector. */
    public SupportTier supportTier() {
        return linkedConnectors().stream()
                .filter(c -> c.supportTier() != null)
                .max(Comparator.comparing(Connector::getUpdated, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(Connector::supportTier)
                .orElse(null);
    }
}
