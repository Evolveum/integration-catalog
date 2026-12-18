/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.evolveum.midpoint.integration.catalog.dto.MidpointVersionDto;
import com.evolveum.midpoint.integration.catalog.object.IntegrationMethodType;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ResponseValidationAdviceTest {

    private static final MidpointVersionDto VALID = new MidpointVersionDto(1, "4.8", "4.8 LTS", false);
    private static final MidpointVersionDto INVALID = new MidpointVersionDto(null, null, null, false);

    private final ResponseValidationAdvice advice = new ResponseValidationAdvice();

    @Test
    void validBodyIsSentUnchanged() {
        assertThat(write(VALID)).isSameAs(VALID);
        assertThat(write(List.of(VALID, VALID))).isEqualTo(List.of(VALID, VALID));
    }

    @Test
    void invalidBodyIsNotSent() {
        assertThatThrownBy(() -> write(INVALID))
                .isInstanceOfSatisfying(ResponseValidationException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                    assertThat(fields(e.getErrors())).containsExactly("id", "version");
                    assertThat(e.getReason()).contains("GET /api/test").contains("version");
                });
    }

    @Test
    void listElementsAreNamedByIndex() {
        assertThat(fields(ResponseValidationAdvice.errorsOf(List.of(VALID, INVALID))))
                .containsExactly("[1].id", "[1].version");
    }

    @Test
    void pageContentIsChecked() {
        assertThat(fields(ResponseValidationAdvice.errorsOf(new PageImpl<>(List.of(INVALID)))))
                .containsExactly("content[0].id", "content[0].version");
    }

    @Test
    void entityIsRefused() {
        IntegrationMethodType entity = new IntegrationMethodType().setId(1).setDisplayName("Connector");

        assertThat(fields(ResponseValidationAdvice.errorsOf(entity))).containsExactly("(body)");
        assertThat(fields(ResponseValidationAdvice.errorsOf(List.of(entity)))).containsExactly("[0]");
    }

    @Test
    void plainValuesPass() {
        assertThat(ResponseValidationAdvice.errorsOf("text")).isEmpty();
        assertThat(ResponseValidationAdvice.errorsOf(42L)).isEmpty();
        assertThat(ResponseValidationAdvice.errorsOf(null)).isEmpty();
        assertThat(ResponseValidationAdvice.errorsOf(List.of("a", "b"))).isEmpty();
    }

    private Object write(Object body) {
        return advice.beforeBodyWrite(body, null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/api/test")),
                new ServletServerHttpResponse(new MockHttpServletResponse()));
    }

    private static List<String> fields(List<InvalidField> errors) {
        return errors.stream().map(InvalidField::field).toList();
    }
}
