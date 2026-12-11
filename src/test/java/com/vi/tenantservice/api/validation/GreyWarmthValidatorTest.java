package com.vi.tenantservice.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vi.tenantservice.api.exception.TenantBadRequestException;
import com.vi.tenantservice.api.model.MultilingualTenantDTO;
import com.vi.tenantservice.api.model.Theming;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Grautonwärme (ORISO-Frontend#2926 decision C, ORISO-Admin#1374): -12 (cool) to +12 (warm), null
 * means "not set". Out-of-range values are refused with 400 both by the request bean validation
 * generated from the OpenAPI contract and by the service-side check for callers that skip it.
 */
class GreyWarmthValidatorTest {

  private static jakarta.validation.ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void setUpValidator() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void closeValidator() {
    factory.close();
  }

  @ParameterizedTest
  @ValueSource(ints = {-13, 13, Integer.MIN_VALUE, Integer.MAX_VALUE})
  void validate_should_rejectAGreyWarmthOutsideMinusTwelveToTwelve(int greyWarmth) {
    var theming = new Theming().greyWarmth(greyWarmth);

    assertThatThrownBy(() -> GreyWarmthValidator.validate(theming))
        .isInstanceOf(TenantBadRequestException.class)
        .hasMessageContaining("greyWarmth");
  }

  @ParameterizedTest
  @ValueSource(ints = {-12, -1, 0, 1, 12})
  void validate_should_acceptAGreyWarmthInRange(int greyWarmth) {
    assertThatCode(() -> GreyWarmthValidator.validate(new Theming().greyWarmth(greyWarmth)))
        .doesNotThrowAnyException();
  }

  @Test
  void validate_should_acceptAnUnsetGreyWarmthAndAMissingTheming() {
    assertThatCode(() -> GreyWarmthValidator.validate(new Theming())).doesNotThrowAnyException();
    assertThatCode(() -> GreyWarmthValidator.validate(null)).doesNotThrowAnyException();
  }

  @ParameterizedTest
  @ValueSource(ints = {-13, 13})
  void requestBeanValidation_should_rejectAGreyWarmthOutOfRange(int greyWarmth) {
    var tenant = new MultilingualTenantDTO("Träger").theming(new Theming().greyWarmth(greyWarmth));

    assertThat(validator.validate(tenant))
        .anySatisfy(
            violation ->
                assertThat(violation.getPropertyPath().toString()).isEqualTo("theming.greyWarmth"));
  }

  @ParameterizedTest
  @ValueSource(ints = {-12, 0, 12})
  void requestBeanValidation_should_acceptAGreyWarmthInRange(int greyWarmth) {
    var theming = new Theming().greyWarmth(greyWarmth);

    assertThat(validator.validate(theming)).isEmpty();
  }

  @Test
  void requestBeanValidation_should_acceptAnUnsetGreyWarmth() {
    assertThat(validator.validate(new Theming())).isEmpty();
  }
}
