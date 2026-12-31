package com.pocketwise.security;

import com.pocketwise.config.PocketwiseProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Computes the token that replaces a refresh token when it is rotated. Because the replacement is a keyed function of
 * the old token, a client that never received it can be given the same one again, although only hashes are stored.
 * Without the server key the replacement can't be worked out from the old token.
 */
@Component
public class RefreshTokenSuccessor {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String KEY_LABEL = "pocketwise/refresh-token-successor/v1";

    private final SecretKey key;

    public RefreshTokenSuccessor(PocketwiseProperties properties) {
        // A separate key derived from the JWT secret, so the two uses never share key material.
        this.key = new SecretKeySpec(hmac(JwtKeys.hmacKey(properties), KEY_LABEL), ALGORITHM);
    }

    public String of(String rawToken) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(key, rawToken));
    }

    private static byte[] hmac(SecretKey key, String value) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
