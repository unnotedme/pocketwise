package com.pocketwise.bank.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LocalAesGcmTokenCipherTest {

    static final String K1 = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    static final String K2 = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());
    final UUID connection = UUID.randomUUID();

    @Test
    void roundTripsWithoutStoringThePlaintext() {
        var cipher = new LocalAesGcmTokenCipher(Map.of("k1", K1), "k1");
        TokenCipher.Sealed sealed = cipher.seal("access-sandbox-secret", connection);
        assertThat(sealed.keyId()).isEqualTo("k1");
        assertThat(new String(sealed.ciphertext(), StandardCharsets.ISO_8859_1)).doesNotContain("access-sandbox");
        assertThat(cipher.open(sealed, connection)).isEqualTo("access-sandbox-secret");
        // A fresh IV each time.
        assertThat(cipher.seal("access-sandbox-secret", connection).ciphertext()).isNotEqualTo(sealed.ciphertext());
    }

    @Test
    void aTokenIsBoundToItsConnection() {
        var cipher = new LocalAesGcmTokenCipher(Map.of("k1", K1), "k1");
        TokenCipher.Sealed sealed = cipher.seal("token", connection);
        assertThatThrownBy(() -> cipher.open(sealed, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void tamperingIsDetected() {
        var cipher = new LocalAesGcmTokenCipher(Map.of("k1", K1), "k1");
        TokenCipher.Sealed sealed = cipher.seal("access-secret-value", connection);
        byte[] bytes = sealed.ciphertext().clone();
        bytes[bytes.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.open(new TokenCipher.Sealed("k1", bytes), connection))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("access-secret-value");
    }

    @Test
    void oldKeysStillOpenAfterRotation() {
        TokenCipher.Sealed old = new LocalAesGcmTokenCipher(Map.of("k1", K1), "k1").seal("token", connection);
        var rotated = new LocalAesGcmTokenCipher(Map.of("k1", K1, "k2", K2), "k2");
        assertThat(rotated.open(old, connection)).isEqualTo("token");
        assertThat(rotated.seal("token", connection).keyId()).isEqualTo("k2");
        assertThatThrownBy(() -> new LocalAesGcmTokenCipher(Map.of("k2", K2), "k2").open(old, connection))
                .hasMessageContaining("No key configured");
    }

    @Test
    void rejectsWeakOrMissingKeys() {
        assertThatThrownBy(() -> new LocalAesGcmTokenCipher(Map.of("k1", ""), "k1")).hasMessageContaining("32");
        assertThatThrownBy(() -> new LocalAesGcmTokenCipher(Map.of("k1", "c2hvcnQ="), "k1")).hasMessageContaining("32");
        assertThatThrownBy(() -> new LocalAesGcmTokenCipher(Map.of("k1", "!!"), "k1")).hasMessageContaining("base64");
        assertThatThrownBy(() -> new LocalAesGcmTokenCipher(Map.of("k1", K1), "k9")).hasMessageContaining("active-key-id");
    }
}
