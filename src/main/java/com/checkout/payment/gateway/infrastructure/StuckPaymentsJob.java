package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.service.SettleStuckPaymentsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Settles stuck payments on a timer. It doesn't wait for an alert, because payments must be settled
 * even while nobody collects metrics. Every gateway runs it, and the payment's version lets one
 * win.
 */
public class StuckPaymentsJob {

  private static final Logger LOG = LoggerFactory.getLogger(StuckPaymentsJob.class);

  private final SettleStuckPaymentsService service;

  public StuckPaymentsJob(SettleStuckPaymentsService service) {
    this.service = service;
  }

  @Scheduled(fixedDelayString = "${payments.stuck.settle-every}")
  public void run() {
    try {
      service.settle();
    } catch (RuntimeException e) {
      LOG.warn("Stuck payments could not be settled: {}", e.getClass().getSimpleName());
    }
  }
}
