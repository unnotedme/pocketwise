package com.pocketwise.security;

import com.pocketwise.config.PocketwiseProperties;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

final class JwtKeys {

    private JwtKeys() {}

    static SecretKey hmacKey(PocketwiseProperties properties) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(properties.jwt().secret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("POCKETWISE_JWT_SECRET must be base64 encoded");
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("POCKETWISE_JWT_SECRET must decode to at least 32 bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
