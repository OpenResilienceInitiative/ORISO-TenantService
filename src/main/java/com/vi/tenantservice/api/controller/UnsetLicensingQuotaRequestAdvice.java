package com.vi.tenantservice.api.controller;

import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import java.lang.reflect.Type;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * A-W3: a Träger without a user quota is read back as {@code licensing: {allowedNumberOfUsers:
 * null}}, but the request schema requires the number. Clients that echo the read model on save (the
 * Admin, scripts) were refused with 400. Before validation runs, such an empty licensing object is
 * treated like an omitted one, which keeps the stored quota unchanged. The response contract stays
 * as it is.
 */
@ControllerAdvice
public class UnsetLicensingQuotaRequestAdvice extends RequestBodyAdviceAdapter {

  @Override
  public boolean supports(
      MethodParameter methodParameter,
      Type targetType,
      Class<? extends HttpMessageConverter<?>> converterType) {
    // Only the update echoes a stored read model; a create must still send a quota it names.
    return MultilingualTenantDTO.class.equals(targetType)
        && methodParameter.getMethod() != null
        && "updateTenant".equals(methodParameter.getMethod().getName());
  }

  @Override
  public Object afterBodyRead(
      Object body,
      HttpInputMessage inputMessage,
      MethodParameter parameter,
      Type targetType,
      Class<? extends HttpMessageConverter<?>> converterType) {
    if (body instanceof MultilingualTenantDTO tenant
        && tenant.getLicensing() != null
        && tenant.getLicensing().getAllowedNumberOfUsers() == null) {
      tenant.setLicensing(null);
    }
    return body;
  }
}
