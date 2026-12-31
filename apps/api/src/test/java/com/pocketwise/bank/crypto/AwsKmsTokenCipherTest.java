package com.pocketwise.bank.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.DecryptRequest;
import software.amazon.awssdk.services.kms.model.DecryptResponse;
import software.amazon.awssdk.services.kms.model.EncryptRequest;
import software.amazon.awssdk.services.kms.model.EncryptResponse;
import software.amazon.awssdk.services.kms.model.InvalidCiphertextException;

/** Our use of KMS against a stand-in that enforces the encryption context the way KMS documents it. No AWS calls. */
class AwsKmsTokenCipherTest {

    static final class FakeKms implements KmsClient {
        Map<String, String> context;
        SdkBytes plaintext;
        String keyId;

        @Override
        public EncryptResponse encrypt(EncryptRequest r) {
            context = r.encryptionContext();
            plaintext = r.plaintext();
            keyId = r.keyId();
            return EncryptResponse.builder().ciphertextBlob(SdkBytes.fromUtf8String("opaque")).build();
        }

        @Override
        public DecryptResponse decrypt(DecryptRequest r) {
            if (!r.encryptionContext().equals(context) || !r.keyId().equals(keyId)) {
                throw InvalidCiphertextException.builder().message("details from AWS").build();
            }
            return DecryptResponse.builder().plaintext(plaintext).build();
        }

        @Override
        public String serviceName() {
            return "kms";
        }

        @Override
        public void close() {}
    }

    final FakeKms kms = new FakeKms();
    final AwsKmsTokenCipher cipher = new AwsKmsTokenCipher(kms, "alias/test");

    @Test
    void sealsAndOpensWithTheConfiguredKeyAndConnection() {
        UUID connection = UUID.randomUUID();
        TokenCipher.Sealed sealed = cipher.seal("access-secret", connection);
        assertThat(kms.keyId).isEqualTo("alias/test");
        assertThat(kms.context).containsExactlyEntriesOf(Map.of("pocketwise.connection", connection.toString()));
        assertThat(sealed.keyId()).hasSizeLessThanOrEqualTo(40); // financial_connections.token_key_id
        assertThat(cipher.open(sealed, connection)).isEqualTo("access-secret");
    }

    @Test
    void aTokenMovedToAnotherConnectionDoesNotOpen() {
        TokenCipher.Sealed sealed = cipher.seal("access-secret", UUID.randomUUID());
        assertThatThrownBy(() -> cipher.open(sealed, UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("access-secret").hasMessageNotContaining("details from AWS");
    }

    @Test
    void refusesTokensSealedWithALocalKeyAndAMissingKeyId() {
        assertThatThrownBy(() -> cipher.open(new TokenCipher.Sealed("k1", new byte[40]), UUID.randomUUID()))
                .hasMessageContaining("reconnect");
        assertThatThrownBy(() -> new AwsKmsTokenCipher(kms, " ")).hasMessageContaining("POCKETWISE_BANK_KMS_KEY_ID");
    }
}
