package com.vi.tenantservice.api.service;

import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import org.springframework.stereotype.Service;

@Service
public class ConfigurationFileLoader {

  public File loadFrom(final String filePath) {
    try {
      return Path.of(filePath).toAbsolutePath().toFile();
    } catch (InvalidPathException ignored) {
      // The parser exception contains the complete configured path.
      throw new IllegalStateException("Invalid configuration file path");
    }
  }
}
