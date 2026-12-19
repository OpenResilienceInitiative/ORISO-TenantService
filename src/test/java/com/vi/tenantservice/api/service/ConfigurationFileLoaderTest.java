package com.vi.tenantservice.api.service;

import static com.vi.tenantservice.api.util.LogAssertions.assertPrivateLogs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigurationFileLoaderTest {
  private final ConfigurationFileLoader loader = new ConfigurationFileLoader();

  @Test
  void preservesRelativeAndAbsoluteFileNames(@TempDir Path temp) {
    var file = Path.of("defaults #1 + 100%.json");
    assertThat(loader.loadFrom(file.toString())).isEqualTo(file.toAbsolutePath().toFile());
    assertThat(loader.loadFrom(temp.resolve(file).toString()))
        .isEqualTo(temp.resolve(file).toFile());
  }

  @Test
  void rejectsInvalidNamesWithoutExposingThePath() {
    assertPrivateLogs(
        ConfigurationFileLoader.class,
        () ->
            assertThatThrownBy(() -> loader.loadFrom("private-path\0defaults.json"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("private-path")
                .hasNoCause(),
        "private-path");
  }
}
