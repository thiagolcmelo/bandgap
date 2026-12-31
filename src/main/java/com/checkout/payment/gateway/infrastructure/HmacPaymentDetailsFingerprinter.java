package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * An HMAC is a hash that needs a secret. There are few enough card numbers to try them all against
 * a plain hash, but not without the secret.
 */
public class HmacPaymentDetailsFingerprinter implements PaymentDetailsFingerprinter {

  private static final String ALGORITHM = "HmacSHA256";
  private static final int SECRET_BYTES = 32;

  /** The fields are digits and currency codes, so none of them can contain it. */
  private static final String SEPARATOR = "|";

  private final SecretKey secret;

  public HmacPaymentDetailsFingerprinter(SecretKey secret) {
    this.secret = secret;
  }

  /** Good for as long as the fingerprints are kept in memory. Stored ones need a fixed secret. */
  public static HmacPaymentDetailsFingerprinter withRandomSecret() {
    byte[] bytes = new byte[SECRET_BYTES];
    new SecureRandom().nextBytes(bytes);
    return new HmacPaymentDetailsFingerprinter(new SecretKeySpec(bytes, ALGORITHM));
  }

  @Override
  public PaymentDetailsFingerprint fingerprint(CardDetails card, Money money) {
    String request =
        String.join(
            SEPARATOR,
            card.number().value(),
            Integer.toString(card.expiry().month()),
            Integer.toString(card.expiry().year()),
            Long.toString(money.amount()),
            money.currency().name());
    return new PaymentDetailsFingerprint(HexFormat.of().formatHex(hmac(request)));
  }

  private byte[] hmac(String text) {
    try {
      // A Mac keeps state between calls, so threads can't share one.
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(secret);
      return mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Every Java platform must support " + ALGORITHM, e);
    }
  }
}
