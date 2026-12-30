package com.vi.tenantservice.api.controller;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import com.vi.tenantservice.api.config.RestTemplateConfig;
import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.api.model.WelcomeMessageDTO;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

class WebLoggingDefaultsTest {
  @ParameterizedTest
  @ValueSource(strings = {"application.properties", "application-local.properties"})
  void frameworkLogsProtectSettingsAndRejectedInput(String profile) throws IOException {
    var config = PropertiesLoaderUtils.loadProperties(new ClassPathResource(profile));
    var level = Level.toLevel(config.getProperty("logging.level.org.springframework.web"), null);
    assertThat(level).as(profile).isNotNull();
    var client =
        new RestTemplateConfig()
            .restTemplate(
                new StaticListableBeanFactory().getBeanProvider(ObservationRegistry.class));
    var server = MockRestServiceServer.bindTo(client).build();
    var url = "http://catalogue.fixture.invalid/consultingtypes/7";
    server.expect(requestTo(url)).andRespond(withSuccess());

    @RestController
    class SettingsFixture {
      @PutMapping("/save")
      public void save() {
        var change =
            new ConsultingTypePatchDTO()
                .welcomeMessage(new WelcomeMessageDTO().welcomeMessageText("private-welcome"));
        client.patchForObject(url, change, Void.class);
        throw new TenantBadRequestException("private-rejection");
      }
    }

    var mvc =
        MockMvcBuilders.standaloneSetup(new SettingsFixture())
            .setControllerAdvice(new ExceptionHandlerAdvice())
            .build();
    assertPrivateLogs(
        "org.springframework.web",
        level,
        () ->
            assertThatCode(() -> mvc.perform(put("/save")).andExpect(status().isBadRequest()))
                .doesNotThrowAnyException(),
        "private-welcome",
        "private-rejection");
    server.verify();
  }
}
