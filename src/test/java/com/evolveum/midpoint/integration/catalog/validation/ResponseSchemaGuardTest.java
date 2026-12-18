/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodCapabilityStateDto;
import com.evolveum.midpoint.integration.catalog.dto.IntegrationMethodObjectCapabilitiesDto;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Keeps every response inside its schema: a handler may return only plain values or types that
 * validate themselves, and those may hold only the same. An entity, whose fields are the table's,
 * fails here before it can be sent.
 */
class ResponseSchemaGuardTest {

    private static final String BASE_PACKAGE = "com.evolveum.midpoint.integration.catalog";

    /** Values with no rules of their own. */
    private static final Set<Class<?>> PLAIN = Set.of(void.class, Void.class, String.class, Boolean.class,
            boolean.class, Long.class, long.class, Integer.class, int.class, byte[].class, Object.class);

    /** Request types inside a response, checked by the response that holds them (IntegrationMethodDto). */
    private static final Set<Class<?>> CHECKED_BY_HOLDER = Set.of(
            IntegrationMethodObjectCapabilitiesDto.class, IntegrationMethodCapabilityStateDto.class);

    @Test
    void everyResponseTypeValidatesItself() throws Exception {
        List<String> problems = new ArrayList<>();
        Set<Class<?>> seen = new HashSet<>();
        List<Method> handlers = handlers();
        assertThat(handlers).as("handlers found").hasSizeGreaterThan(40);

        for (Method handler : handlers) {
            String where = handler.getDeclaringClass().getSimpleName() + "." + handler.getName();
            check(handler.getGenericReturnType(), where, problems, seen);
        }
        assertThat(problems).isEmpty();
    }

    private static void check(Type type, String where, List<String> problems, Set<Class<?>> seen) {
        if (type instanceof WildcardType wildcard) {
            check(wildcard.getUpperBounds()[0], where, problems, seen);
            return;
        }
        if (type instanceof ParameterizedType parameterized) {
            Class<?> raw = (Class<?>) parameterized.getRawType();
            if (raw == ResponseEntity.class || Collection.class.isAssignableFrom(raw) || raw == Page.class) {
                for (Type argument : parameterized.getActualTypeArguments()) {
                    check(argument, where, problems, seen);
                }
                return;
            }
            if (raw == Map.class) {
                problems.add(where + ": a Map has no schema");
                return;
            }
            type = raw;
        }
        if (!(type instanceof Class<?> clazz) || PLAIN.contains(clazz) || clazz.isEnum()
                || clazz.getName().startsWith("java.time.") || clazz.getName().startsWith("java.util.UUID")) {
            return;
        }
        if (clazz.isAnnotationPresent(Entity.class)) {
            problems.add(where + ": entity " + clazz.getSimpleName());
            return;
        }
        if (CHECKED_BY_HOLDER.contains(clazz)) {
            return;
        }
        if (!ValidatedResponse.class.isAssignableFrom(clazz)) {
            problems.add(where + ": " + clazz.getName() + " does not implement ValidatedResponse");
            return;
        }
        if (seen.add(clazz) && clazz.isRecord()) {
            for (RecordComponent component : clazz.getRecordComponents()) {
                check(component.getGenericType(), clazz.getSimpleName() + "." + component.getName(), problems, seen);
            }
        }
    }

    private static List<Method> handlers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        List<Method> handlers = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            for (Method method : Class.forName(definition.getBeanClassName()).getDeclaredMethods()) {
                if (AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    handlers.add(method);
                }
            }
        }
        return handlers;
    }
}
