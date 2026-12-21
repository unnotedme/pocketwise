package com.pocketwise.bank.provider.plaid;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.pocketwise.bank.provider.ProviderException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PlaidWebhookVerifierTest {

    static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    static final String BODY = "{\"webhook_type\":\"TRANSACTIONS\",\"webhook_code\":\"SYNC_UPDATES_AVAILABLE\"}";

    final ECKey key = generate("kid-1");
    final PlaidWebhookVerifier verifier = new PlaidWebhookVerifier(Clock.fixed(NOW, ZoneOffset.UTC));

    static ECKey generate(String kid) {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID(kid).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    String sign(ECKey signer, String body, Instant iat) throws Exception {
        JWSObject jws = new JWSObject(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(signer.getKeyID())
                .type(JOSEObjectType.JWT).build(),
                new Payload(Map.of("iat", iat.getEpochSecond(), "request_body_sha256", sha256(body))));
        jws.sign(new ECDSASigner(signer));
        return jws.serialize();
    }

    static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    String publicJwk(String kid) {
        return key.toPublicJWK().toJSONString();
    }

    @Test
    void acceptsAFreshSignatureOverTheExactBodyAndCachesTheKey() throws Exception {
        AtomicInteger fetches = new AtomicInteger();
        String header = sign(key, BODY, NOW.minusSeconds(30));
        assertThatCode(() -> verifier.verify(BODY, header, kid -> {
            fetches.incrementAndGet();
            return publicJwk(kid);
        })).doesNotThrowAnyException();
        verifier.verify(BODY, header, kid -> {
            fetches.incrementAndGet();
            return publicJwk(kid);
        });
        org.assertj.core.api.Assertions.assertThat(fetches).hasValue(1);
    }

    @Test
    void rejectsAChangedBody() throws Exception {
        String header = sign(key, BODY, NOW);
        assertThatThrownBy(() -> verifier.verify(BODY.replace("SYNC", "SINK"), header, this::publicJwk))
                .isInstanceOf(ProviderException.class).hasMessageContaining("body hash");
    }

    @Test
    void rejectsAnOldSignature() throws Exception {
        String header = sign(key, BODY, NOW.minusSeconds(6 * 60));
        assertThatThrownBy(() -> verifier.verify(BODY, header, this::publicJwk)).hasMessageContaining("stale");
    }

    @Test
    void rejectsAnotherKeysSignature() throws Exception {
        String header = sign(generate("kid-1"), BODY, NOW);
        assertThatThrownBy(() -> verifier.verify(BODY, header, this::publicJwk)).hasMessageContaining("signature");
    }

    @Test
    void rejectsMissingHeadersAndOtherAlgorithms() throws Exception {
        assertThatThrownBy(() -> verifier.verify(BODY, null, this::publicJwk)).isInstanceOf(ProviderException.class);
        assertThatThrownBy(() -> verifier.verify(BODY, "not-a-jws", this::publicJwk)).isInstanceOf(ProviderException.class);
        JWSObject hs = new JWSObject(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("kid-1").build(),
                new Payload(Map.of("iat", NOW.getEpochSecond(), "request_body_sha256", sha256(BODY))));
        hs.sign(new MACSigner("0123456789abcdef0123456789abcdef".getBytes()));
        assertThatThrownBy(() -> verifier.verify(BODY, hs.serialize(), this::publicJwk))
                .hasMessageContaining("algorithm");
    }
}
