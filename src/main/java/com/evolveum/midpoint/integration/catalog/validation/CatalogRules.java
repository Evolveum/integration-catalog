/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodCapabilityGroupDto;
import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodObjectCapabilitiesDto;
import com.evolveum.midpoint.integration.catalog.dto.MaintainerInputDto;
import com.evolveum.midpoint.integration.catalog.object.BuildFrameworkType;
import com.evolveum.midpoint.integration.catalog.object.ConnectorBundle;

/**
 * Rules shared by several request types, so a value such as a connector version is held to the
 * same format wherever it is sent. See docs/request-validation-rules.md.
 */
public final class CatalogRules {

    /** Varchar columns without a tighter limit of their own. */
    public static final int TEXT_MAX = 255;
    public static final int CONNECTOR_VERSION_MAX = 64;

    /** Integration method revisions are always major.minor. */
    public static final Pattern REVISION = Pattern.compile("\\d+\\.\\d+");
    /** Starts with a number: 2.4, 1.0.0, 1.5.2.0-SNAPSHOT. */
    public static final Pattern CONNECTOR_VERSION = Pattern.compile("\\d+[0-9A-Za-z.+_-]*");
    /** A fully qualified Java class name. */
    public static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)+");
    /** As the forms require: no spaces, ending in .git. */
    public static final Pattern GIT_URL = Pattern.compile("\\S+\\.git");
    public static final Pattern HTTP_URL = Pattern.compile("https?://\\S+");
    /** A numeric id sent as text, as the build pipeline sends them. */
    public static final Pattern DIGITS = Pattern.compile("\\d{1,9}");
    public static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+");

    private static final Pattern NUMERIC_VERSION = Pattern.compile("\\d+(\\.\\d+)*");

    private CatalogRules() {
    }

    public static void revision(RequestValidation v, String field, String value) {
        if (v.required(field, value)) {
            v.matches(field, value, REVISION, "a revision like 1.0");
        }
    }

    /** Passes for null; presence is a separate check. */
    public static boolean connectorVersion(RequestValidation v, String field, String value) {
        return v.maxLength(field, value, CONNECTOR_VERSION_MAX)
                && v.matches(field, value, CONNECTOR_VERSION, "a version starting with a number, like 1.0.0");
    }

    /**
     * A connector version range; from ≤ to is checked only when both are plain dotted numbers, as
     * the forms compare them.
     */
    public static void connectorVersionRange(RequestValidation v, String fromField, String from,
                                             String toField, String to, boolean fromRequired) {
        boolean fromValid = fromRequired ? v.required(fromField, from) && connectorVersion(v, fromField, from)
                : isBlank(from) || connectorVersion(v, fromField, from);
        boolean toValid = isBlank(to) || connectorVersion(v, toField, to);
        if (fromValid && toValid && !isBlank(from) && !isBlank(to)
                && NUMERIC_VERSION.matcher(from).matches() && NUMERIC_VERSION.matcher(to).matches()
                && CatalogReferenceData.compareVersions(from, to) > 0) {
            v.reject(toField, "Must not be lower than " + fromField + ".");
        }
    }

    /** midpoint_version ids: each must exist, and min must not come after max. */
    public static void midpointRange(RequestValidation v, String minField, Integer min,
                                     String maxField, Integer max, boolean minRequired) {
        if (minRequired && !v.required(minField, min)) {
            return;
        }
        OptionalInt minOrder = midpointVersion(v, minField, min);
        OptionalInt maxOrder = midpointVersion(v, maxField, max);
        if (minOrder.isPresent() && maxOrder.isPresent() && minOrder.getAsInt() > maxOrder.getAsInt()) {
            v.reject(maxField, "Must not be an older midPoint version than " + minField + ".");
        }
    }

    private static OptionalInt midpointVersion(RequestValidation v, String field, Integer id) {
        if (id == null) {
            return OptionalInt.empty();
        }
        OptionalInt order = v.referenceData().midpointVersionOrder(id);
        if (order.isEmpty()) {
            v.reject(field, "Unknown midPoint version.");
        }
        return order;
    }

    /** integration_method_type ids: at least one, each known, none twice. */
    public static void methodTypes(RequestValidation v, String field, List<Integer> typeIds) {
        if (!v.requiredNonEmpty(field, typeIds) || !v.noNullElements(field, typeIds)) {
            return;
        }
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < typeIds.size(); i++) {
            Integer id = typeIds.get(i);
            if (!seen.add(id)) {
                v.reject(field + "[" + i + "]", "Listed twice.");
            } else if (!v.referenceData().integrationMethodTypeExists(id)) {
                v.reject(field + "[" + i + "]", "Unknown integration method type.");
            }
        }
    }

    /** An integration method's objects, each validated on its own and none stated twice. */
    public static void methodCapabilities(RequestValidation v, String field,
                                          List<IntegrationMethodObjectCapabilitiesDto> objects, int objectClassMax) {
        v.each(field, objects);
        noDuplicates(v, field, objects, IntegrationMethodObjectCapabilitiesDto::objectClass, "objectClass");
        if (objects != null) {
            for (int i = 0; i < objects.size(); i++) {
                if (objects.get(i) != null) {
                    v.maxLength(field + "[" + i + "].objectClass", objects.get(i).objectClass(), objectClassMax);
                }
            }
        }
    }

    /** A connector's capability groups, each validated on its own and no object class stated twice. */
    public static void connectorCapabilities(RequestValidation v, String field,
                                             List<IntegrationMethodCapabilityGroupDto> groups) {
        v.each(field, groups);
        noDuplicates(v, field, groups,
                group -> Boolean.TRUE.equals(group.resourceWide()) ? null : group.objectClass(), "objectClass");
    }

    /**
     * The build a Jenkins callback is about: a bundle version or, from older callers, a connector
     * version. One complete pair is needed; blank counts as absent, as the pipeline sends a
     * parameter it was not given as an empty string.
     */
    public static void buildIdentity(RequestValidation v, String bundleVersionId, String bundleVersionRevision,
                                     String connectorVersionId, String connectorVersionRevision) {
        boolean bundlePair = pair(v, "connectorBundleVersionId", bundleVersionId,
                "connectorBundleVersionRevision", bundleVersionRevision);
        boolean connectorPair = pair(v, "connectorVersionId", connectorVersionId,
                "connectorVersionRevision", connectorVersionRevision);
        if (!bundlePair && !connectorPair && isBlank(bundleVersionId) && isBlank(connectorVersionId)
                && isBlank(bundleVersionRevision) && isBlank(connectorVersionRevision)) {
            v.reject("connectorBundleVersionId",
                    "Either the bundle version or the connector version must be given (id and revision).");
        }
    }

    /** Whether the pair is complete and valid; a half pair is rejected. */
    private static boolean pair(RequestValidation v, String idField, String id, String revisionField, String revision) {
        if (isBlank(id) && isBlank(revision)) {
            return false;
        }
        boolean valid = v.required(idField, id) & v.required(revisionField, revision);
        if (!isBlank(id)) {
            valid &= v.matches(idField, id, DIGITS, "a number");
        }
        return valid & v.maxLength(revisionField, revision, TEXT_MAX);
    }

    /**
     * The fields a new connector is created from, shared by the publish wizard and add-connector.
     * Description and capabilities are checked by the caller.
     */
    public static void newConnector(RequestValidation v, NewConnector c) {
        if (v.required("displayName", c.displayName())) {
            v.maxLength("displayName", c.displayName(), TEXT_MAX);
        }
        if (v.required("version", c.version())) {
            connectorVersion(v, "version", c.version());
        }
        v.required("license", c.license());
        if (c.framework() == null && c.buildFramework() == null) {
            v.reject("framework", "Either the framework or the build framework is required.");
        } else if (c.framework() == ConnectorBundle.FrameworkType.JAVA_BASED) {
            v.required("buildFramework", c.buildFramework());
        }
        if (v.required("maintainer", c.maintainer())) {
            v.nested("maintainer", c.maintainer());
        }
        if (v.required("gitCloneUrl", c.gitCloneUrl()) && v.maxLength("gitCloneUrl", c.gitCloneUrl(), TEXT_MAX)) {
            v.matches("gitCloneUrl", c.gitCloneUrl(), GIT_URL, "a git link ending in .git");
        }
        if (v.required("commitTag", c.commitTag())) {
            v.maxLength("commitTag", c.commitTag(), TEXT_MAX);
        }
        className(v, "className", c.className());
        link(v, "projectHomepage", c.projectHomepage());
        v.maxLength("pathToProject", c.pathToProject(), TEXT_MAX);
        v.maxLength("bundleDisplayName", c.bundleDisplayName(), TEXT_MAX);
    }

    /** What {@link #newConnector} checks, whichever request carries it. */
    public record NewConnector(String displayName, String version, ConnectorBundle.LicenseType license,
                               ConnectorBundle.FrameworkType framework, BuildFrameworkType buildFramework,
                               MaintainerInputDto maintainer, String gitCloneUrl, String commitTag,
                               String className, String projectHomepage, String pathToProject,
                               String bundleDisplayName) {
    }

    /** Optional; when given, a fully qualified class name. */
    public static void className(RequestValidation v, String field, String value) {
        if (!isBlank(value) && v.maxLength(field, value, TEXT_MAX)) {
            v.matches(field, value, CLASS_NAME, "a fully qualified class name");
        }
    }

    /** Optional text that, when given, must be a link. */
    public static void link(RequestValidation v, String field, String value) {
        if (!isBlank(value) && v.maxLength(field, value, TEXT_MAX)) {
            v.matches(field, value, HTTP_URL, "an http(s) link");
        }
    }

    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static <T> void noDuplicates(RequestValidation v, String field, List<T> items,
                                         Function<T, String> key, String keyName) {
        if (items == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            T item = items.get(i);
            String value = item == null ? null : key.apply(item);
            if (!isBlank(value) && !seen.add(value.trim().toLowerCase())) {
                v.reject(field + "[" + i + "]." + keyName, "Listed twice.");
            }
        }
    }
}
