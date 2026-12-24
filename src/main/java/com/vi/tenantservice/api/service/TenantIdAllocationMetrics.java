package com.vi.tenantservice.api.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Counts what happens to tenant IDs (TEN-INV-M4, ORISO-TenantService#146). TenantService and
 * AgencyService share the metric name; the {@code resource} tag tells them apart. The IDs
 * themselves are never a tag.
 */
@Component
public class TenantIdAllocationMetrics {

  static final String METRIC = "oriso.id.allocation.events";

  public enum Event {
    /** AUTO mode handed out the smallest free ID. */
    AUTO_ALLOCATED,
    /** The wanted ID was already taken; AUTO mode counts every lost attempt. */
    COLLISION,
    /** An ID became assignable again. */
    RELEASED,
    /** AUTO mode found no ID within its retry budget. */
    EXHAUSTED;

    String tag() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  private final EnumMap<Event, Counter> counters = new EnumMap<>(Event.class);

  public TenantIdAllocationMetrics(MeterRegistry registry) {
    for (var event : Event.values()) {
      counters.put(
          event,
          Counter.builder(METRIC)
              .description("ID allocations, collisions, releases and exhausted retry budgets")
              .tag("resource", "tenant")
              .tag("event", event.tag())
              .register(registry));
    }
  }

  public void record(Event event) {
    counters.get(event).increment();
  }

  /** Counts only once the surrounding transaction commits; without one, right away. */
  public void recordAfterCommit(Event event) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      record(event);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            record(event);
          }
        });
  }
}
