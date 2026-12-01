package com.vi.tenantservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.vi.tenantservice.api.model.Licensing;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

class UnsetLicensingQuotaRequestAdviceTest {

  private final UnsetLicensingQuotaRequestAdvice advice = new UnsetLicensingQuotaRequestAdvice();

  private static MethodParameter bodyOf(String controllerMethod) {
    var method =
        Arrays.stream(TenantController.class.getMethods())
            .filter(m -> m.getName().equals(controllerMethod))
            .findFirst()
            .orElseThrow();
    var index = Arrays.asList(method.getParameterTypes()).indexOf(MultilingualTenantDTO.class);
    return new MethodParameter(method, index);
  }

  @Test
  void appliesToTheUpdateOnly() {
    assertThat(
            advice.supports(
                bodyOf("updateTenant"),
                MultilingualTenantDTO.class,
                MappingJackson2HttpMessageConverter.class))
        .isTrue();
    assertThat(
            advice.supports(
                bodyOf("createTenant"),
                MultilingualTenantDTO.class,
                MappingJackson2HttpMessageConverter.class))
        .isFalse();
  }

  @Test
  void treatsAnUnsetQuotaAsAnOmittedLicensingBlock() {
    var body = new MultilingualTenantDTO().licensing(new Licensing());

    advice.afterBodyRead(
        body,
        null,
        bodyOf("updateTenant"),
        MultilingualTenantDTO.class,
        MappingJackson2HttpMessageConverter.class);

    assertThat(body.getLicensing()).isNull();
  }

  @Test
  void keepsASetQuota() {
    var body = new MultilingualTenantDTO().licensing(new Licensing().allowedNumberOfUsers(5));

    advice.afterBodyRead(
        body,
        null,
        bodyOf("updateTenant"),
        MultilingualTenantDTO.class,
        MappingJackson2HttpMessageConverter.class);

    assertThat(body.getLicensing().getAllowedNumberOfUsers()).isEqualTo(5);
  }
}
