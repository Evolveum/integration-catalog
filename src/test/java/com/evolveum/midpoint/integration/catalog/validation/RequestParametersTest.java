/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

class RequestParametersTest {

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "2.15", "10.3"})
    void revisionLikeMajorMinorPasses(String revision) {
        assertThatCode(() -> RequestParameters.revision(revision)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.0.0", "v1.0", "latest", " "})
    void otherRevisionsAreRejected(String revision) {
        assertThat(fieldsRejectedBy(() -> RequestParameters.revision(revision))).containsExactly("revision");
    }

    @Test
    void searchPageWithinLimitsPasses() {
        assertThatCode(() -> RequestParameters.searchPage(RequestParameters.SEARCH_SIZE_MAX, 0))
                .doesNotThrowAnyException();
    }

    @Test
    void searchPageOutOfLimitsNamesBothParameters() {
        assertThat(fieldsRejectedBy(() -> RequestParameters.searchPage(RequestParameters.SEARCH_SIZE_MAX + 1, -1)))
                .containsExactly("size", "page");
        assertThat(fieldsRejectedBy(() -> RequestParameters.searchPage(0, 0))).containsExactly("size");
    }

    @ParameterizedTest
    @ValueSource(strings = {"guide.txt", "Setup guide (2).pdf", "a_b-c.yaml"})
    void storedTutorialNamesPass(String name) {
        assertThatCode(() -> RequestParameters.tutorialFileName(name)).doesNotThrowAnyException();
    }

    /** Blank once deleted the method's whole (empty) folder; the others name no stored file. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", ".", "..", "../secret.txt", "/", "a\\b.txt", "x:y.txt"})
    void otherTutorialNamesAreRejected(String name) {
        assertThat(fieldsRejectedBy(() -> RequestParameters.tutorialFileName(name))).containsExactly("name");
    }

    @Test
    void uploadWithoutFileNameIsRejected() {
        MockMultipartFile nameless = new MockMultipartFile("file", null, "text/plain", "x".getBytes());
        MockMultipartFile named = new MockMultipartFile("file", "guide.txt", "text/plain", "x".getBytes());

        assertThat(fieldsRejectedBy(() -> RequestParameters.uploadedFile(nameless))).containsExactly("file");
        assertThatCode(() -> RequestParameters.uploadedFile(named)).doesNotThrowAnyException();
    }

    @Test
    void connectorVersionCheckNamesEveryBadParameter() {
        assertThatCode(() -> RequestParameters.connectorVersionCheck("connector-ldap",
                "com.evolveum.polygon.connector.ldap.LdapConnector", "3.9.1", 5)).doesNotThrowAnyException();

        assertThat(fieldsRejectedBy(() -> RequestParameters.connectorVersionCheck(" ", "Ldap", "6.55 beta", 0)))
                .containsExactly("bundleName", "version", "className", "excludeConnectorId");
    }

    private static java.util.List<String> fieldsRejectedBy(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        RequestValidationException failure = catchThrowableOfType(RequestValidationException.class, call);
        assertThat(failure).as("rejected").isNotNull();
        return failure.getErrors().stream().map(InvalidField::field).toList();
    }
}
