/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import java.lang.reflect.Type;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Validates every {@link ValidatedRequest} body as soon as it is read, so no controller can skip
 * it and no controller code runs on an invalid request.
 */
@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class RequestValidationAdvice extends RequestBodyAdviceAdapter {

    private final ReferenceData referenceData;

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (body instanceof ValidatedRequest request) {
            RequestValidation validation = new RequestValidation(referenceData);
            request.validate(validation);
            if (!validation.errors().isEmpty()) {
                // Logged because the sender may be a pipeline whose failure nobody watches.
                log.info("Rejected {}: {}", requestLine(), validation.errors());
                validation.throwIfInvalid();
            }
        }
        return body;
    }

    private static String requestLine() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest().getMethod() + " " + attributes.getRequest().getRequestURI()
                : "request";
    }
}
