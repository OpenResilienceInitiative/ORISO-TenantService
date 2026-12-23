package com.vi.tenantservice.api.config;

import com.vi.tenantservice.api.model.SessionPolicy;
import com.vi.tenantservice.api.model.SessionPolicySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * Keeps fractional, string or numeric-boolean JSON values from silently changing a sign-out rule
 * (ORISO-TenantService#400). Missing values stay null and are refused by {@code
 * SessionPolicyRules#validate}.
 */
@Configuration
public class SessionPolicyJacksonConfig {
  @Bean
  public JacksonModule sessionPolicyModule() {
    SimpleModule module = new SimpleModule();
    module.addDeserializer(SessionPolicySettings.class, new StrictSettingsDeserializer());
    return module;
  }

  private static class StrictSettingsDeserializer extends ValueDeserializer<SessionPolicySettings> {
    @Override
    public SessionPolicySettings deserialize(JsonParser parser, DeserializationContext context) {
      JsonNode node = context.readTree(parser);
      if (!node.isObject()) {
        return context.reportInputMismatch(
            SessionPolicySettings.class, "Settings must be an object");
      }
      return new SessionPolicySettings(
          policy(node, "asker", context),
          policy(node, "consultant", context),
          revision(node, context));
    }

    private SessionPolicy policy(JsonNode parent, String userType, DeserializationContext context) {
      JsonNode node = parent.get(userType);
      if (node == null || node.isNull()) return null;
      if (!node.isObject()) {
        return context.reportInputMismatch(
            SessionPolicySettings.class, "%s must be an object", userType);
      }
      return new SessionPolicy(
          integer(node, "inactivityMinutes", context),
          bool(node, "staySignedInEnabled", context),
          integer(node, "staySignedInMaxDays", context));
    }

    private Integer integer(JsonNode node, String field, DeserializationContext context) {
      JsonNode value = node.get(field);
      if (value == null || value.isNull()) return null;
      if (!value.isIntegralNumber() || !value.canConvertToInt()) {
        return context.reportInputMismatch(
            SessionPolicySettings.class, "%s must be an integer", field);
      }
      return value.intValue();
    }

    private Boolean bool(JsonNode node, String field, DeserializationContext context) {
      JsonNode value = node.get(field);
      if (value == null || value.isNull()) return null;
      if (!value.isBoolean()) {
        return context.reportInputMismatch(
            SessionPolicySettings.class, "%s must be true or false", field);
      }
      return value.booleanValue();
    }

    private Long revision(JsonNode node, DeserializationContext context) {
      JsonNode value = node.get("revision");
      if (value == null || value.isNull()) return null;
      if (!value.isIntegralNumber() || !value.canConvertToLong()) {
        return context.reportInputMismatch(
            SessionPolicySettings.class, "revision must be an integer");
      }
      return value.longValue();
    }
  }
}
