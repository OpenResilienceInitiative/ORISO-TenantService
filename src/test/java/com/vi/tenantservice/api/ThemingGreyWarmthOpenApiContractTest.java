package com.vi.tenantservice.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Grautonwärme (ORISO-Frontend#2926 decision C): the Frontend and the Admin generate clients from
 * this file, so the field's contract is pinned here and not only in the implementation.
 */
class ThemingGreyWarmthOpenApiContractTest {

  @Test
  @SuppressWarnings("unchecked")
  void theming_should_offerAnOptionalNullableGreyWarmthFromMinusTwelveToTwelve()
      throws IOException {
    Map<String, Object> specification =
        new Yaml().load(Files.readString(Path.of("api/tenantservice.yaml")));
    var theming =
        (Map<String, Object>)
            ((Map<String, Object>)
                    ((Map<String, Object>) specification.get("components")).get("schemas"))
                .get("Theming");
    var greyWarmth =
        (Map<String, Object>) ((Map<String, Object>) theming.get("properties")).get("greyWarmth");

    assertThat(greyWarmth).isNotNull();
    assertThat(greyWarmth.get("type")).isEqualTo("integer");
    assertThat(greyWarmth.get("format")).isEqualTo("int32");
    assertThat(greyWarmth.get("minimum")).isEqualTo(-12);
    assertThat(greyWarmth.get("maximum")).isEqualTo(12);
    assertThat(greyWarmth.get("nullable")).isEqualTo(true);
    assertThat((List<String>) theming.get("required")).isNull();
  }
}
