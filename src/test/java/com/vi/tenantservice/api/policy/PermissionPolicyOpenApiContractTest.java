package com.vi.tenantservice.api.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class PermissionPolicyOpenApiContractTest {

  @Test
  @SuppressWarnings("unchecked")
  void openApi_shouldExposeTheTypedRegistryAndFourStatePolicyContract() throws IOException {
    Map<String, Object> specification =
        new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var components = (Map<String, Object>) specification.get("components");
    var paths = (Map<String, Object>) specification.get("paths");
    var schemas = (Map<String, Object>) components.get("schemas");
    var mode = (Map<String, Object>) schemas.get("PermissionPolicyMode");
    var featureKey = (Map<String, Object>) schemas.get("PermissionFeatureKey");
    var booleanPolicy = (Map<String, Object>) schemas.get("BooleanPermissionPolicy");
    var consentValue = (Map<String, Object>) schemas.get("CaseHandoverConsentValue");
    var consentPolicy = (Map<String, Object>) schemas.get("ConsentPermissionPolicy");
    var controls = (Map<String, Object>) schemas.get("TenantAdminControls");
    var controlProperties = (Map<String, Object>) controls.get("properties");

    assertThat((List<String>) mode.get("enum")).containsExactly("ENFORCED", "SUGGESTED");
    assertThat((List<String>) featureKey.get("enum"))
        .containsExactlyInAnyOrder(
            Arrays.stream(PermissionFeature.values())
                .map(PermissionFeature::apiKey)
                .toArray(String[]::new));
    assertThat((List<String>) booleanPolicy.get("required")).containsExactly("value", "mode");
    assertThat((List<String>) consentValue.get("enum"))
        .containsExactly("OPT_IN", "OPT_OUT", "NONE");
    assertThat((Map<String, Object>) consentPolicy.get("properties")).containsKey("silent");
    assertThat((List<String>) consentPolicy.get("required")).containsExactly("value", "mode");
    for (String schemaName :
        List.of(
            "BooleanPermissionPolicy",
            "ConsentPermissionPolicy",
            "ExplanationLevelPermissionPolicy",
            "IntegerPermissionPolicy",
            "StringListPermissionPolicy",
            "MultilingualTextPermissionPolicy")) {
      var policySchema = (Map<String, Object>) schemas.get(schemaName);
      var properties = (Map<String, Object>) policySchema.get("properties");
      var inherited = (Map<String, Object>) properties.get("inherited");
      assertThat(inherited)
          .as(schemaName + ".inherited")
          .containsEntry("type", "boolean")
          .doesNotContainEntry("readOnly", true);
    }
    assertThat(controlProperties).containsKey("permissionPolicies");
    assertThat(controlProperties).containsKey("caseHandoverPolicies");
    assertThat(schemas)
        .containsKeys(
            "IntegerPermissionPolicy",
            "StringListPermissionPolicy",
            "MultilingualTextPermissionPolicy",
            "CaseHandoverReasonPolicy",
            "CaseHandoverPolicies");
    var reasonPolicy = (Map<String, Object>) schemas.get("CaseHandoverReasonPolicy");
    var reasonRequired = (List<String>) reasonPolicy.get("required");
    var reasonProperties = (Map<String, Object>) reasonPolicy.get("properties");
    assertThat(reasonRequired).contains("clientConsentRequired");
    assertThat(reasonRequired).doesNotContain("clientConsent");
    assertThat((Map<String, Object>) reasonProperties.get("clientConsent"))
        .containsEntry("$ref", "#/components/schemas/ConsentPermissionPolicy");
    var legacyConsent = (Map<String, Object>) reasonProperties.get("clientConsentRequired");
    assertThat(legacyConsent).containsEntry("deprecated", true);
    assertThat(legacyConsent).containsEntry("$ref", "#/components/schemas/BooleanPermissionPolicy");
    var duration = (Map<String, Object>) schemas.get("IntegerPermissionPolicy");
    var durationValue =
        (Map<String, Object>) ((Map<String, Object>) duration.get("properties")).get("value");
    assertThat(durationValue.get("minimum")).isEqualTo(15);
    assertThat(durationValue.get("multipleOf")).isEqualTo(15);
    assertThat(durationValue).doesNotContainKey("maximum");
    assertThat(paths).containsKey("/tenantadmin/{id}/permission-policies");
  }

  /**
   * #319 - consumer contract for the internal group chat recipient scope. UserService (scope
   * check), Admin (setting UI) and Frontend (picker) build against exactly these names and values.
   */
  @Test
  @SuppressWarnings("unchecked")
  void openApi_shouldExposeTheInternalGroupChatRecipientScopeContract() throws IOException {
    Map<String, Object> specification =
        new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var schemas =
        (Map<String, Object>)
            ((Map<String, Object>) specification.get("components")).get("schemas");

    var scope = (Map<String, Object>) schemas.get("InternalGroupChatRecipientScope");
    assertThat((List<String>) scope.get("enum")).containsExactly("PLATFORM", "TENANT", "AGENCY");

    var scopePolicy = (Map<String, Object>) schemas.get("RecipientScopePermissionPolicy");
    assertThat((List<String>) scopePolicy.get("required")).containsExactly("value", "mode");
    var scopePolicyProperties = (Map<String, Object>) scopePolicy.get("properties");
    assertThat((Map<String, Object>) scopePolicyProperties.get("value"))
        .containsEntry("$ref", "#/components/schemas/InternalGroupChatRecipientScope");
    assertThat((Map<String, Object>) scopePolicyProperties.get("mode"))
        .containsEntry("$ref", "#/components/schemas/PermissionPolicyMode");
    assertThat((Map<String, Object>) scopePolicyProperties.get("inherited"))
        .containsEntry("readOnly", true);

    var group = (Map<String, Object>) schemas.get("InternalGroupChatPolicies");
    var groupProperties = (Map<String, Object>) group.get("properties");
    assertThat((Map<String, Object>) groupProperties.get("recipientScope"))
        .containsEntry("$ref", "#/components/schemas/RecipientScopePermissionPolicy");

    // platform preset, Traeger-resolved read/write and the public payload the Frontend reads
    for (String carrier :
        List.of("TenantAdminControls", "TenantPermissionPolicies", "RestrictedTenantDTO")) {
      var properties =
          (Map<String, Object>) ((Map<String, Object>) schemas.get(carrier)).get("properties");
      assertThat(refOf((Map<String, Object>) properties.get("internalGroupChat")))
          .as(carrier + ".internalGroupChat")
          .containsEntry("$ref", "#/components/schemas/InternalGroupChatPolicies");
    }

    // a Traeger write against a platform requirement is a documented 400, not an undocumented error
    var paths = (Map<String, Object>) specification.get("paths");
    var put =
        (Map<String, Object>)
            ((Map<String, Object>) paths.get("/tenantadmin/{id}/permission-policies")).get("put");
    assertThat((Map<Object, Object>) put.get("responses")).containsKey(400);
  }

  /**
   * ADR-032 / #365 - consumer contract for the calendar policies. UserService (visibility check),
   * Admin (setting UI) and Frontend (calendar) build against exactly these names and values.
   */
  @Test
  @SuppressWarnings("unchecked")
  void openApi_shouldExposeTheCalendarPolicyContract() throws IOException {
    Map<String, Object> specification =
        new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var schemas =
        (Map<String, Object>)
            ((Map<String, Object>) specification.get("components")).get("schemas");

    var scope = (Map<String, Object>) schemas.get("CalendarVisibilityScope");
    assertThat((List<String>) scope.get("enum")).containsExactly("AGENCY", "TENANT", "PLATFORM");

    var scopePolicy = (Map<String, Object>) schemas.get("CalendarVisibilityScopePolicy");
    assertThat((List<String>) scopePolicy.get("required")).containsExactly("value", "mode");
    var scopePolicyProperties = (Map<String, Object>) scopePolicy.get("properties");
    assertThat((Map<String, Object>) scopePolicyProperties.get("value"))
        .containsEntry("$ref", "#/components/schemas/CalendarVisibilityScope");
    assertThat((Map<String, Object>) scopePolicyProperties.get("mode"))
        .containsEntry("$ref", "#/components/schemas/PermissionPolicyMode");
    assertThat((Map<String, Object>) scopePolicyProperties.get("inherited"))
        .containsEntry("readOnly", true);

    var calendar = (Map<String, Object>) schemas.get("CalendarPolicies");
    var calendarProperties = (Map<String, Object>) calendar.get("properties");
    assertThat(calendarProperties).containsOnlyKeys("visibilityScope", "showAskerUsernames");
    assertThat((Map<String, Object>) calendarProperties.get("visibilityScope"))
        .containsEntry("$ref", "#/components/schemas/CalendarVisibilityScopePolicy");
    assertThat((Map<String, Object>) calendarProperties.get("showAskerUsernames"))
        .containsEntry("$ref", "#/components/schemas/BooleanPermissionPolicy");

    // platform preset, Traeger-resolved read/write and the public payload the Frontend reads
    for (String carrier :
        List.of("TenantAdminControls", "TenantPermissionPolicies", "RestrictedTenantDTO")) {
      var properties =
          (Map<String, Object>) ((Map<String, Object>) schemas.get(carrier)).get("properties");
      assertThat(refOf((Map<String, Object>) properties.get("calendar")))
          .as(carrier + ".calendar")
          .containsEntry("$ref", "#/components/schemas/CalendarPolicies");
    }
    var publicCalendar =
        (Map<String, Object>)
            ((Map<String, Object>)
                    ((Map<String, Object>) schemas.get("RestrictedTenantDTO")).get("properties"))
                .get("calendar");
    assertThat(publicCalendar).containsEntry("readOnly", true);
  }

  /** The property's own {@code $ref}, or the first entry of its {@code allOf} wrapper. */
  @SuppressWarnings("unchecked")
  private static Map<String, Object> refOf(Map<String, Object> property) {
    if (property.containsKey("allOf")) {
      return ((List<Map<String, Object>>) property.get("allOf")).get(0);
    }
    return property;
  }

  @Test
  @SuppressWarnings("unchecked")
  void openApiExposesSeparateOptionalAccountPolicyKeysWithCompatibleDefaults() throws IOException {
    Map<String, Object> spec = new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var schemas =
        (Map<String, Object>) ((Map<String, Object>) spec.get("components")).get("schemas");
    var properties =
        (Map<String, Object>) ((Map<String, Object>) schemas.get("Settings")).get("properties");
    var keys =
        (List<String>) ((Map<String, Object>) schemas.get("PermissionFeatureKey")).get("enum");
    assertThat(keys).doesNotContain("featureAskerEmailCollectionLiveChatEnabled");
    assertThat(properties).doesNotContainKey("featureAskerEmailCollectionLiveChatEnabled");
    for (String key :
        List.of(
            "featureAskerEmailCollectionAgencyCounsellingEnabled",
            "featureDisplayNameEditableAgencyCounsellingEnabled",
            "featureDisplayNameEditableLiveChatEnabled",
            "featureDisplayNameEditableSelfHelpEnabled",
            "featureAskerEmailCollectionSelfHelpEnabled")) {
      assertThat(keys).contains(key);
      assertThat(properties).containsKey(key);
      var field = (Map<String, Object>) properties.get(key);
      assertThat(field).containsEntry("type", "boolean");
      assertThat(
              (List<String>)
                  ((Map<String, Object>) schemas.get("Settings"))
                      .getOrDefault("required", List.of()))
          .doesNotContain(key);
      assertThat(field).doesNotContainKey("default");
    }
  }

  @Test
  void accountPolicyInputDistinguishesOmissionNullFalseAndTrueWhileDomainDefaultsRemainTrue()
      throws Exception {
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    for (String key :
        List.of(
            "featureAskerEmailCollectionAgencyCounsellingEnabled",
            "featureDisplayNameEditableAgencyCounsellingEnabled",
            "featureDisplayNameEditableLiveChatEnabled",
            "featureDisplayNameEditableSelfHelpEnabled",
            "featureAskerEmailCollectionSelfHelpEnabled")) {
      String getter = "get" + Character.toUpperCase(key.charAt(0)) + key.substring(1);
      assertThat(
              com.vi.tenantservice.api.model.Settings.class
                  .getMethod(getter)
                  .invoke(mapper.readValue("{}", com.vi.tenantservice.api.model.Settings.class)))
          .isNull();
      for (String value : List.of("null", "false", "true")) {
        var input =
            mapper.readValue(
                "{\"" + key + "\":" + value + "}", com.vi.tenantservice.api.model.Settings.class);
        assertThat(com.vi.tenantservice.api.model.Settings.class.getMethod(getter).invoke(input))
            .isEqualTo("null".equals(value) ? null : Boolean.valueOf(value));
      }
      var domain =
          mapper.valueToTree(new com.vi.tenantservice.api.model.TenantSettings().applyDefaults());
      assertThat(domain.path(key).asBoolean()).isTrue();
      assertThat(
              com.vi.tenantservice.api.policy.PermissionFeature.byApiKey(key)
                  .orElseThrow()
                  .defaultValue())
          .isTrue();
    }
  }
}
