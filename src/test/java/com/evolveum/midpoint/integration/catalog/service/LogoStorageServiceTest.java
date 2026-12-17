/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.configuration.LogoStorageProperties;
import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.repository.ApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.json.JsonMapper;

/**
 * logo_path must never lead outside the logo folder: neither a client can set it, nor is a stored
 * value outside the folder ever read or deleted.
 */
class LogoStorageServiceTest {

    @TempDir
    Path root;

    private Path logos;
    private Path secret;
    private ApplicationService applicationService;
    private AuthService authService;
    private LogoStorageService service;

    @BeforeEach
    void setUp() throws IOException {
        logos = Files.createDirectories(root.resolve("logos"));
        secret = Files.writeString(root.resolve("secret.txt"), "secret");
        Files.write(logos.resolve("logo.png"), new byte[] {1, 2, 3});
        applicationService = mock(ApplicationService.class);
        authService = mock(AuthService.class);
        service = new LogoStorageService(new LogoStorageProperties(logos.toString(), 0),
                applicationService, authService, mock(ApplicationRepository.class));
    }

    @Test
    void loadsLogoStoredInTheFolder() {
        assertArrayEquals(new byte[] {1, 2, 3}, service.loadLogoBytes("logo.png"));
    }

    @Test
    void refusesToReadOutsideTheFolder() {
        assertNull(service.loadLogoBytes("../secret.txt"));
        assertNull(service.loadLogoBytes(secret.toString()));
        assertNull(service.loadLogoBytes("sub/../../secret.txt"));
    }

    @Test
    void refusesToDeleteOutsideTheFolder() {
        Application application = new Application();
        application.setId(UUID.randomUUID());
        application.setLifecycleState(Application.ApplicationLifecycleType.IN_REVIEW);
        application.setLogoPath("../secret.txt");
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("u3");
        when(applicationService.getApplication(application.getId())).thenReturn(application);
        when(authService.canEditUnpublishedApplication("u3", application)).thenReturn(true);

        service.deleteLogo(application.getId(), authentication);

        assertTrue(Files.exists(secret));
    }

    @Test
    void clientCannotSetLogoPath() {
        Application application = JsonMapper.builder().build()
                .readValue("{\"displayName\":\"App\",\"logoPath\":\"../secret.txt\"}", Application.class);

        assertNull(application.getLogoPath());
    }
}
