/*
 * Copyright (c) 2010-2025 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import com.evolveum.midpoint.integration.catalog.configuration.LogoStorageProperties;
import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.repository.ApplicationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class LogoStorageService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/gif", "image/svg+xml", "image/webp"
    );

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp"
    );

    private final LogoStorageProperties logoStorageProperties;
    private final ApplicationService applicationService;
    private final AuthService authService;
    private final ApplicationRepository applicationRepository;
    private final Path basePath;

    public LogoStorageService(LogoStorageProperties logoStorageProperties, ApplicationService applicationService, AuthService authService,
                              ApplicationRepository applicationRepository) {
        this.logoStorageProperties = logoStorageProperties;
        this.applicationService = applicationService;
        this.authService = authService;
        this.applicationRepository = applicationRepository;
        this.basePath = Paths.get(logoStorageProperties.basePath()).toAbsolutePath().normalize();
        log.info("Logo storage base path resolved to: {}", this.basePath);
        validateAndInitializeStorageDirectory();
    }

    private void validateAndInitializeStorageDirectory() {
        try {
            if (!Files.exists(basePath)) {
                Files.createDirectories(basePath);
                log.info("Created logo storage directory: {}", basePath);
            }
            if (!Files.isDirectory(basePath)) {
                throw new IllegalStateException("Logo storage path is not a directory: " + basePath);
            }
            if (!Files.isWritable(basePath)) {
                throw new IllegalStateException("Logo storage directory is not writable: " + basePath);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create logo storage directory: " + basePath, e);
        }
    }

    public void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Logo file is required");
        }
        if (file.getSize() > logoStorageProperties.maxSizeBytes()) {
            throw new IllegalArgumentException(
                    "Logo file size exceeds maximum allowed size of " + logoStorageProperties.maxSizeBytes() + " bytes");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new IllegalArgumentException("Invalid content type '" + contentType + "'");
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename != null) {
            String extension = getFileExtension(originalFilename).toLowerCase();
            if (!ALLOWED_EXTENSIONS.contains(extension)) {
                throw new IllegalArgumentException("Invalid file extension '" + extension + "'");
            }
        }
    }

    public String generateSafeFileName(String originalFilename) {
        return UUID.randomUUID().toString() + getFileExtension(originalFilename);
    }

    @Transactional
    public void saveLogo(UUID applicationId, MultipartFile file, Authentication authentication) throws IOException {
        Application application = applicationService.getApplication(applicationId);

        if (application.getLifecycleState() == Application.ApplicationLifecycleType.ACTIVE) {
            if (!authService.isSuperuser(authentication.getName())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only a superuser may edit a logo of application.");
            }
        } else if (!authService.canEditUnpublishedApplication(authentication.getName(), application)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not allowed to edit the logo of this application.");
        }

        validateFile(file);
        deleteLogoFile(application.getLogoPath());

        String safeFileName = generateSafeFileName(file.getOriginalFilename());
        Path targetPath = basePath.resolve(safeFileName);
        Files.createDirectories(basePath);
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);

        application.setLogoPath(safeFileName);
        log.info("Saved logo for application {}: {}", application.getId(), safeFileName);
        applicationRepository.save(application);
    }

    @Transactional
    public void deleteLogo(UUID applicationId, Authentication authentication) {
        Application application = applicationService.getApplication(applicationId);

        if (application.getLifecycleState() == Application.ApplicationLifecycleType.ACTIVE) {
            if (!authService.isSuperuser(authentication.getName())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only a superuser may delete a logo of application.");
            }
        } else if (!authService.canEditUnpublishedApplication(authentication.getName(), application)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not allowed to delete the logo of this application.");
        }

        if (application.getLogoPath() != null) {
            deleteLogoFile(application.getLogoPath());
        }
        application.setLogoPath(null);
        log.info("Deleted logo for application {}", application.getId());
        applicationRepository.save(application);
    }

    public byte[] loadLogoBytes(String logoPath) {
        if (logoPath == null || logoPath.isBlank()) {
            return null;
        }
        Path filePath = storedFile(logoPath);
        if (filePath == null || !Files.isRegularFile(filePath)) {
            log.warn("Logo file not found: {}", logoPath);
            return null;
        }
        try {
            return Files.readAllBytes(filePath);
        } catch (IOException e) {
            log.error("Failed to read logo file: {}", filePath, e);
            return null;
        }
    }

    /**
     * The stored logo file, or null when the name is anything but a plain file name in the logo
     * folder: logo_path is read from the database and must never reach a file outside it.
     */
    private Path storedFile(String logoPath) {
        try {
            Path name = Paths.get(logoPath);
            Path file = basePath.resolve(name).normalize();
            if (name.getNameCount() != 1 || name.isAbsolute() || !basePath.equals(file.getParent())) {
                log.warn("Refused logo path outside the logo folder: {}", logoPath);
                return null;
            }
            return file;
        } catch (InvalidPathException e) {
            log.warn("Refused invalid logo path: {}", logoPath);
            return null;
        }
    }

    private void deleteLogoFile(String logoPath) {
        if (logoPath == null || logoPath.isBlank()) {
            return;
        }
        Path filePath = storedFile(logoPath);
        if (filePath == null) {
            return;
        }
        try {
            if (Files.isRegularFile(filePath)) {
                Files.delete(filePath);
                log.info("Deleted logo file: {}", filePath);
            }
        } catch (IOException e) {
            log.error("Failed to delete logo file: {}", filePath, e);
        }
    }

    private String getFileExtension(String filename) {
        if (filename == null) return "";
        int lastDot = filename.lastIndexOf('.');
        return lastDot == -1 ? "" : filename.substring(lastDot);
    }

    public boolean logoExists(String logoPath) {
        if (logoPath == null || logoPath.isBlank()) return false;
        Path file = storedFile(logoPath);
        return file != null && Files.exists(file);
    }

    public String getBasePath() {
        return logoStorageProperties.basePath();
    }

    public long getMaxSizeBytes() {
        return logoStorageProperties.maxSizeBytes();
    }
}
