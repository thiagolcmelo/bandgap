package com.checkout.payment.gateway.infrastructure;

import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprint;
import com.checkout.payment.gateway.application.port.PaymentDetailsFingerprinter;
import com.checkout.payment.gateway.domain.valueobject.CardDetails;
import com.checkout.payment.gateway.domain.valueobject.Money;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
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

  private HmacPaymentDetailsFingerprinter(byte[] secret) {
    this.secret = new SecretKeySpec(secret, ALGORITHM);
  }

  /**
   * @param base64 at least 32 random bytes, for example from {@code openssl rand -base64 32}
   * @throws IllegalArgumentException if it isn't that. The message doesn't quote it.
   */
  public static HmacPaymentDetailsFingerprinter withSecret(String base64) {
    byte[] secret = decode(base64);
    if (secret.length < SECRET_BYTES) {
      throw invalidSecret();
    }
    return new HmacPaymentDetailsFingerprinter(secret);
  }

  /** Good for as long as the fingerprints are kept in memory. Stored ones need a fixed secret. */
  public static HmacPaymentDetailsFingerprinter withRandomSecret() {
    byte[] bytes = new byte[SECRET_BYTES];
    new SecureRandom().nextBytes(bytes);
    return new HmacPaymentDetailsFingerprinter(bytes);
  }

  @Override
  public PaymentDetailsFingerprint fingerprint(CardDetails card, Money money) {
    String details =
        String.join(
            SEPARATOR,
            card.number().value(),
            Integer.toString(card.expiry().month()),
            Integer.toString(card.expiry().year()),
            Long.toString(money.amount()),
            money.currency().name());
    return new PaymentDetailsFingerprint(HexFormat.of().formatHex(hmac(details)));
  }

  private static byte[] decode(String base64) {
    try {
      return Base64.getDecoder().decode(base64);
    } catch (IllegalArgumentException e) {
      throw invalidSecret();
    }
  }

  private static IllegalArgumentException invalidSecret() {
    return new IllegalArgumentException(
        "The fingerprint secret must be at least %d bytes in Base64".formatted(SECRET_BYTES));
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
