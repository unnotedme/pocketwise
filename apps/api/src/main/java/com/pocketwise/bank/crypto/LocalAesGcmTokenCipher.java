package com.pocketwise.bank.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM with keys supplied by configuration (a secret manager in deployed environments). Layout:
 * 12-byte random IV followed by ciphertext and 16-byte tag. A KMS-backed implementation can replace this
 * without a data migration because every row records the key id it was sealed with.
 */
public final class LocalAesGcmTokenCipher implements TokenCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, SecretKey> keys = new HashMap<>();
    private final String activeKeyId;

    public LocalAesGcmTokenCipher(Map<String, String> base64Keys, String activeKeyId) {
        if (activeKeyId == null || !base64Keys.containsKey(activeKeyId)) {
            throw new IllegalStateException("pocketwise.bank.active-key-id must name one of pocketwise.bank.token-keys");
        }
        base64Keys.forEach((id, value) -> {
            byte[] raw;
            try {
                raw = Base64.getDecoder().decode(value.strip());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Bank token key '" + id + "' is not valid base64");
            }
            if (raw.length != 32) {
                throw new IllegalStateException("Bank token key '" + id
                        + "' must be 32 random bytes, base64-encoded (set POCKETWISE_BANK_TOKEN_KEY)");
            }
            keys.put(id, new SecretKeySpec(raw, "AES"));
        });
        this.activeKeyId = activeKeyId;
    }

    @Override
    public Sealed seal(String plaintext, UUID connectionId) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(aad(connectionId));
            byte[] body = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_BYTES + body.length];
            System.arraycopy(iv, 0, out, 0, IV_BYTES);
            System.arraycopy(body, 0, out, IV_BYTES, body.length);
            return new Sealed(activeKeyId, out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Couldn't encrypt the provider token");
        }
    }

    @Override
    public String open(Sealed sealed, UUID connectionId) {
        SecretKey key = keys.get(sealed.keyId());
        if (key == null) {
            throw new IllegalStateException("No key configured for key id '" + sealed.keyId() + "'");
        }
        byte[] data = sealed.ciphertext();
        if (data.length <= IV_BYTES) {
            throw new IllegalStateException("Stored provider token is malformed");
        }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
            c.updateAAD(aad(connectionId));
            return new String(c.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Couldn't decrypt the provider token");
        }
    }

    private static byte[] aad(UUID connectionId) {
        return ("pocketwise.connection:" + connectionId).getBytes(StandardCharsets.UTF_8);
    }
}
