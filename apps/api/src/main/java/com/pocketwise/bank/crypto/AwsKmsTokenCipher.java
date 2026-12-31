package com.pocketwise.bank.crypto;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.kms.KmsClient;

/**
 * Encrypts provider tokens with a customer-managed AWS KMS key. The key never leaves KMS, so a copy of the database and
 * of every application secret is still not enough to read a token. The connection id is the encryption context: KMS
 * refuses to decrypt a token copied onto another connection. Provider tokens are far below the 4,096-byte limit of a
 * direct KMS encryption, so no data keys are needed. AWS rotates the key material itself.
 */
public final class AwsKmsTokenCipher implements TokenCipher {

    static final String KEY_ID = "aws-kms";
    private static final String CONTEXT = "pocketwise.connection";

    private final KmsClient kms;
    private final String key;

    /** {@code key}: the key's ARN or alias (e.g. {@code alias/pocketwise-production-data}). */
    public AwsKmsTokenCipher(KmsClient kms, String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("pocketwise.bank.cipher=kms needs POCKETWISE_BANK_KMS_KEY_ID");
        }
        this.kms = kms;
        this.key = key.strip();
    }

    @Override
    public Sealed seal(String plaintext, UUID connectionId) {
        try {
            byte[] blob = kms.encrypt(r -> r.keyId(key).encryptionContext(context(connectionId))
                    .plaintext(SdkBytes.fromUtf8String(plaintext))).ciphertextBlob().asByteArray();
            return new Sealed(KEY_ID, blob);
        } catch (SdkException e) {
            throw new IllegalStateException("Couldn't encrypt the provider token (" + e.getClass().getSimpleName() + ")");
        }
    }

    @Override
    public String open(Sealed sealed, UUID connectionId) {
        if (!KEY_ID.equals(sealed.keyId())) {
            throw new IllegalStateException("This provider token was not encrypted with KMS; reconnect the bank");
        }
        try {
            return kms.decrypt(r -> r.keyId(key).encryptionContext(context(connectionId))
                    .ciphertextBlob(SdkBytes.fromByteArray(sealed.ciphertext()))).plaintext().asString(StandardCharsets.UTF_8);
        } catch (SdkException e) {
            throw new IllegalStateException("Couldn't decrypt the provider token (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static Map<String, String> context(UUID connectionId) {
        return Map.of(CONTEXT, connectionId.toString());
    }
}
