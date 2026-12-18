/*
 * Copyright (c) 2010-2026 Evolveum and contributors
 *
 * Licensed under the EUPL-1.2 or later.
 */

package com.evolveum.midpoint.integration.catalog.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.evolveum.midpoint.integration.catalog.configuration.FooterProperties;
import com.evolveum.midpoint.integration.catalog.configuration.LinksProperties;
import com.evolveum.midpoint.integration.catalog.object.Application;
import com.evolveum.midpoint.integration.catalog.object.CapabilityState;
import com.evolveum.midpoint.integration.catalog.object.MaintainerType;
import com.evolveum.midpoint.integration.catalog.object.Request;
import com.evolveum.midpoint.integration.catalog.object.Vote;
import com.evolveum.midpoint.integration.catalog.validation.InvalidField;
import com.evolveum.midpoint.integration.catalog.validation.ResponseValidationAdvice;
import org.junit.jupiter.api.Test;

/** The rules the response types check before they are sent. */
class ResponseDtoRulesTest {

    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void integrationMethodNeedsIdentityAndKnownValues() {
        IntegrationMethodDto valid = withComponents(IntegrationMethodDto.class, Map.of(
                "id", ID, "revision", "1.0", "displayName", "LDAP", "lifecycleState", "ACTIVE",
                "framework", "JAVA_BASED", "connectorVersion", "1.5.2"));
        assertThat(errors(valid)).isEmpty();

        IntegrationMethodDto invalid = withComponents(IntegrationMethodDto.class, Map.of(
                "revision", "1", "lifecycleState", "GONE", "framework", "COBOL",
                "connectorVersion", "u", "downloadCount", -1L));
        assertThat(errors(invalid)).containsExactly("id", "revision", "displayName", "connectorVersion",
                "lifecycleState", "framework", "downloadCount");
    }

    /** The request rule would demand lookups and a YES per object; the response checks shape only. */
    @Test
    void integrationMethodCapabilitiesNeedNamesAndStates() {
        IntegrationMethodObjectCapabilitiesDto object = new IntegrationMethodObjectCapabilitiesDto("account",
                Arrays.asList(new IntegrationMethodCapabilityStateDto("create", CapabilityState.NO),
                        new IntegrationMethodCapabilityStateDto(null, null), null));
        IntegrationMethodDto method = withComponents(IntegrationMethodDto.class, Map.of(
                "id", ID, "revision", "1.0", "displayName", "LDAP",
                "objectClassCapabilities", Arrays.asList(object, null)));

        assertThat(errors(method)).containsExactly(
                "objectClassCapabilities[0].capabilities[1].name",
                "objectClassCapabilities[0].capabilities[1].state",
                "objectClassCapabilities[0].capabilities[2]",
                "objectClassCapabilities[1]");
    }

    @Test
    void nestedErrorsCarryTheirPath() {
        MyConnectorDto connector = new MyConnectorDto(7, "LDAP", null, List.of(), List.of(
                new MyConnectorDto.Version("r", "jane", null, "ACTIVE", List.of(
                        new MyConnectorDto.Usage(ID, "App", null, "1", "Method")))));

        assertThat(errors(connector)).containsExactly(
                "versions[0].version",
                "versions[0].usedBy[0].integrationMethodId",
                "versions[0].usedBy[0].revision");
    }

    @Test
    void maintainerNeedsTheFieldItsCategoryNames() {
        assertThat(errors(new MaintainerDto(null, "olivia", null, MaintainerType.USER, "olivia"))).isEmpty();
        assertThat(errors(new MaintainerDto(1L, null, null, MaintainerType.USER, "olivia")))
                .containsExactly("username");
        assertThat(errors(new MaintainerDto(1L, null, null, MaintainerType.ORG, "Acme")))
                .containsExactly("organizationName");
        assertThat(errors(new MaintainerDto(1L, null, null, MaintainerType.EVOLVEUM, "Evolveum"))).isEmpty();
        assertThat(errors(new MaintainerDto(1L, null, null, null, null))).containsExactly("category", "label");
    }

    @Test
    void currentUserRoleIsACatalogRole() {
        assertThat(errors(new CurrentUserDto("olivia", null, null, null, "OrganizationContributor", null, null)))
                .isEmpty();
        assertThat(errors(new CurrentUserDto("olivia", null, null, null, "Admin", null, null)))
                .containsExactly("role");
    }

    @Test
    void enumNamesAreChecked() {
        assertThat(errors(new LicenseTypeDto("APACHE_2", "Apache 2.0"))).isEmpty();
        assertThat(errors(new LicenseTypeDto("GPL", "GPL"))).containsExactly("name");
        assertThat(errors(new ApplicationTagDto(1L, "ldap", "LDAP", "FLAVOUR"))).containsExactly("tagType");
    }

    @Test
    void countsAreNotNegative() {
        assertThat(errors(new CategoryCountDto("LDAP", -1L))).containsExactly("count");
        assertThat(errors(new CapabilityDto("create", null, -2, true))).containsExactly("displayOrder");
    }

    @Test
    void createdApiKeyNeedsItsKeyAndValue() {
        ApiKeyDto key = new ApiKeyDto("k1", "ci", Instant.EPOCH, null, null, null, "ab12", null);
        assertThat(errors(new CreatedApiKeyDto(key, "secret", true))).isEmpty();
        assertThat(errors(new CreatedApiKeyDto(null, null, true))).containsExactly("key", "value");
        assertThat(errors(new CreatedApiKeyDto(new ApiKeyDto(null, null, null, null, null, null, null, null),
                "secret", true))).containsExactly("key.id", "key.name", "key.createdAt");
    }

    @Test
    void requestKeepsItsVotersButNotTheApplicationRow() {
        Application application = new Application();
        application.setId(ID);
        application.setDisplayName("Requested app");
        Request request = new Request();
        request.setId(5L);
        request.setApplication(application);
        request.setRequester("jane");
        Vote vote = new Vote();
        vote.setRequestId(5L);
        vote.setVoter("olivia");
        request.getVotes().add(vote);

        RequestDto dto = RequestDto.from(request);

        assertThat(dto.applicationId()).isEqualTo(ID);
        assertThat(dto.applicationDisplayName()).isEqualTo("Requested app");
        assertThat(dto.votes()).containsExactly(new VoteDto(5L, "olivia"));
        assertThat(dto.votesCount()).isEqualTo(1);
        assertThat(errors(dto)).isEmpty();
        assertThat(Arrays.stream(RequestDto.class.getRecordComponents()).map(RecordComponent::getName))
                .doesNotContain("application");
    }

    @Test
    void requestRules() {
        RequestDto invalid = new RequestDto(null, null, null, null, false, null, null, null,
                new IntegrationMethodTypeDto(null, null, null),
                List.of(new RequestDto.ObjectClass(null, false, Arrays.asList("CREATE", null), List.of(), List.of())),
                List.of(new VoteDto(1L, null)), 3);

        assertThat(errors(invalid)).containsExactly("id", "applicationId", "requester",
                "integrationMethodType.id", "integrationMethodType.displayName",
                "objectClassCapabilities[0].objectName", "objectClassCapabilities[0].capabilities[1]",
                "votes[0].voter", "votesCount");
    }

    @Test
    void configuredLinksMustBeAbsolute() {
        assertThat(errors(new LinksProperties("https://evolveum.com/terms", null, "", null, null, null))).isEmpty();
        assertThat(errors(new LinksProperties("evolveum.com/terms", null, null, null, null, null)))
                .containsExactly("termsOfUse");
    }

    @Test
    void footerLinksNeedLabelAndTarget() {
        FooterProperties footer = new FooterProperties(
                List.of(new FooterProperties.Column("Docs", List.of(
                        new FooterProperties.Link("Tiers", "./support-tiers"),
                        new FooterProperties.Link(null, null)))),
                new FooterProperties.Social("https://linkedin.com/x", null, null, "not a link", null),
                List.of());

        assertThat(errors(footer)).containsExactly("columns[0].items[1].label", "columns[0].items[1].link",
                "social.mastodon");
    }

    private static List<String> errors(Object response) {
        return ResponseValidationAdvice.errorsOf(response).stream().map(InvalidField::field).toList();
    }

    /** A record with the given components and every other one null (false / 0 for primitives). */
    private static <R extends Record> R withComponents(Class<R> type, Map<String, Object> values) {
        Map<String, Object> remaining = new HashMap<>(values);
        RecordComponent[] components = type.getRecordComponents();
        Object[] arguments = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            arguments[i] = remaining.containsKey(components[i].getName())
                    ? remaining.remove(components[i].getName())
                    : defaultOf(types[i]);
        }
        assertThat(remaining).as("unknown components of " + type.getSimpleName()).isEmpty();
        try {
            Constructor<R> constructor = type.getDeclaredConstructor(types);
            return constructor.newInstance(arguments);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object defaultOf(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == int.class) {
            return 0;
        }
        return null;
    }
}
