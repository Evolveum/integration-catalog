/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.springframework.web.multipart.MultipartFile;

/**
 * Rules for path and query parameters, which are not request bodies and so are not reached by
 * {@link RequestValidationAdvice}: the handler calls these first. A failure is the same 400 with
 * {@code errors} as an invalid body.
 */
public final class RequestParameters {

    public static final int SEARCH_SIZE_MAX = 100;

    /** The characters TutorialStorageService leaves in a stored file name. */
    public static final Pattern TUTORIAL_FILE = Pattern.compile("[A-Za-z0-9._() -]{1,255}");
    private static final Pattern DOTS_ONLY = Pattern.compile("\\.+");

    private RequestParameters() {
    }

    /** {@code {revision}} of every /integration-method/{methodId}/{revision} path. */
    public static void revision(String revision) {
        check(v -> CatalogRules.revision(v, "revision", revision));
    }

    public static void searchPage(int size, int page) {
        check(v -> {
            if (size < 1 || size > SEARCH_SIZE_MAX) {
                v.reject("size", "Must be between 1 and " + SEARCH_SIZE_MAX + ".");
            }
            if (page < 0) {
                v.reject("page", "Must not be negative.");
            }
        });
    }

    /** A stored tutorial file, named as the file list returns it. */
    public static void tutorialFileName(String name) {
        check(v -> {
            if (v.required("name", name)
                    && v.matches("name", name, TUTORIAL_FILE, "a tutorial file name as listed")
                    && DOTS_ONLY.matcher(name.trim()).matches()) {
                v.reject("name", "Must be a tutorial file name as listed.");
            }
        });
    }

    /** An upload must carry its file name: the type check reads the extension from it. */
    public static void uploadedFile(MultipartFile file) {
        check(v -> v.required("file", file == null ? null : file.getOriginalFilename()));
    }

    public static void connectorVersionCheck(String bundleName, String className, String version,
                                             Integer excludeConnectorId) {
        check(v -> {
            if (v.required("bundleName", bundleName)) {
                v.maxLength("bundleName", bundleName, CatalogRules.TEXT_MAX);
            }
            if (v.required("version", version)) {
                CatalogRules.connectorVersion(v, "version", version);
            }
            CatalogRules.className(v, "className", className);
            if (excludeConnectorId != null && excludeConnectorId < 1) {
                v.reject("excludeConnectorId", "Must be a connector id.");
            }
        });
    }

    private static void check(Consumer<RequestValidation> rules) {
        RequestValidation validation = new RequestValidation();
        rules.accept(validation);
        validation.throwIfInvalid();
    }
}
