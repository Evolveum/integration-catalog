/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import jakarta.persistence.Entity;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Validates every {@link ValidatedResponse} body right before it is written, including the
 * elements of a list or page, and refuses JPA entities, whose fields are the table's and not the
 * response schema's. An invalid body is not sent: the client gets a 500 and the log the fields.
 */
@ControllerAdvice
public class ResponseValidationAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        List<InvalidField> errors = errorsOf(body);
        if (!errors.isEmpty()) {
            throw new ResponseValidationException(request.getMethod() + " " + request.getURI().getPath(), errors);
        }
        return body;
    }

    /** The invalid fields of a response body; public for tests. */
    public static List<InvalidField> errorsOf(Object body) {
        RequestValidation validation = new RequestValidation();
        if (body instanceof Page<?> page) {
            check(validation, "content", page.getContent());
        } else if (body instanceof Collection<?> values) {
            check(validation, "", values);
        } else {
            check(validation, "", body);
        }
        return validation.errors();
    }

    private static void check(RequestValidation validation, String field, Collection<?> values) {
        List<?> list = new ArrayList<>(values);
        for (int i = 0; i < list.size(); i++) {
            check(validation, field + "[" + i + "]", list.get(i));
        }
    }

    private static void check(RequestValidation validation, String field, Object value) {
        if (value == null) {
            return;
        }
        if (isEntity(value.getClass())) {
            validation.reject(field.isEmpty() ? "(body)" : field,
                    "Entity " + value.getClass().getSimpleName() + " sent as a response; map it to a DTO.");
        } else if (value instanceof ValidatedResponse validated) {
            validated.validate(field.isEmpty() ? validation : validation.at(field));
        }
    }

    /** Walks up because a lazy-loading proxy is a subclass and {@code @Entity} is not inherited. */
    private static boolean isEntity(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.isAnnotationPresent(Entity.class)) {
                return true;
            }
        }
        return false;
    }
}
