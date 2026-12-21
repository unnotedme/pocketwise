package com.pocketwise.bank.provider.plaid;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderException.Code;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Verifies Plaid's {@code Plaid-Verification} header (https://plaid.com/docs/api/webhooks/webhook-verification/):
 * an ES256 JWS whose key is fetched by key id, issued within the last 5 minutes, whose
 * {@code request_body_sha256} claim matches the raw body.
 */
public class PlaidWebhookVerifier {

    private static final Duration MAX_AGE = Duration.ofMinutes(5);

    private final Clock clock;
    private final Map<String, ECKey> keys = new ConcurrentHashMap<>();

    public PlaidWebhookVerifier(Clock clock) {
        this.clock = clock;
    }

    /** {@code fetchKey}: key id → JWK JSON. Throws {@link ProviderException} (BAD_SIGNATURE) on any failure. */
    public void verify(String rawBody, String header, Function<String, String> fetchKey) {
        if (header == null || header.isBlank()) {
            throw bad("missing header");
        }
        try {
            JWSObject jws = JWSObject.parse(header.strip());
            if (!JWSAlgorithm.ES256.equals(jws.getHeader().getAlgorithm()) || jws.getHeader().getKeyID() == null) {
                throw bad("unexpected algorithm");
            }
            String kid = jws.getHeader().getKeyID();
            ECKey key = keys.get(kid);
            if (key == null) {
                key = ECKey.parse(fetchKey.apply(kid));
                keys.put(kid, key);
            }
            if (!jws.verify(new ECDSAVerifier(key))) {
                throw bad("signature mismatch");
            }
            Map<String, Object> claims = jws.getPayload().toJSONObject();
            Object iat = claims.get("iat");
            if (!(iat instanceof Number n)
                    || Instant.ofEpochSecond(n.longValue()).isBefore(clock.instant().minus(MAX_AGE))) {
                throw bad("stale");
            }
            String expected = String.valueOf(claims.get("request_body_sha256"));
            String actual = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(rawBody.getBytes(StandardCharsets.UTF_8)));
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
                throw bad("body hash mismatch");
            }
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            throw bad("unreadable");
        }
    }

    private static ProviderException bad(String why) {
        return new ProviderException(Code.BAD_SIGNATURE, "Webhook verification failed: " + why);
    }
}
