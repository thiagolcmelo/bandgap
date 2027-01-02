package com.checkout.payment.gateway.configuration;

import static com.checkout.payment.gateway.fixtures.TestPayments.CARD;
import static com.checkout.payment.gateway.fixtures.TestPayments.MONEY;
import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Starts only this configuration. Each start stands for a restart of the application. */
class IdempotencyConfigurationTest {

  private static final String SETTING =
      "idempotency.fingerprint-secret=dGhpcyBpcyBub3QgYSBzZWNyZXQsIG9ubHkgYSB0ZXN0";

  private final ApplicationContextRunner application =
      new ApplicationContextRunner()
          .withPropertyValues("persistence.store=in-memory")
          .withUserConfiguration(IdempotencyConfiguration.class);

  @Test
  void configuredSecretSurvivesARestart() {
    ApplicationContextRunner configured = application.withPropertyValues(SETTING);

    assertThat(fingerprintFrom(configured)).isEqualTo(fingerprintFrom(configured));
  }

  @Test
  void withoutASettingEachStartHasItsOwnSecret() {
    assertThat(fingerprintFrom(application)).isNotEqualTo(fingerprintFrom(application));
  }

  @Test
  void applicationDoesNotStartWithAWeakSecret() {
    application
        .withPropertyValues("idempotency.fingerprint-secret=weak")
        .run(context -> assertThat(context).hasFailed());
  }

  private static PaymentDetailsFingerprint fingerprintFrom(ApplicationContextRunner application) {
    AtomicReference<PaymentDetailsFingerprint> fingerprint = new AtomicReference<>();
    application.run(
        context ->
            fingerprint.set(
                context.getBean(PaymentDetailsFingerprinter.class).fingerprint(CARD, MONEY)));
    return fingerprint.get();
  }
}
