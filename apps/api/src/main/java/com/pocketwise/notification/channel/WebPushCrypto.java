package com.pocketwise.notification.channel;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push message encryption (RFC 8291, "aes128gcm" content coding, RFC 8188) and VAPID authentication
 * (RFC 8292) with only JDK crypto and Nimbus JOSE.
 */
public final class WebPushCrypto {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RECORD_SIZE = 4096;
    static final ECParameterSpec P256 = p256();

    private final ECKey vapid;
    private final String publicKeyB64;

    /** {@code publicKey}: base64url uncompressed point (65 bytes); {@code privateKey}: base64url 32-byte scalar. */
    public WebPushCrypto(String publicKey, String privateKey) {
        byte[] pub = b64(publicKey);
        byte[] priv = b64(privateKey);
        if (pub.length != 65 || pub[0] != 4 || priv.length != 32) {
            throw new IllegalStateException("VAPID keys must be a 65-byte P-256 public point and a 32-byte private key");
        }
        this.vapid = new ECKey.Builder(Curve.P_256, Base64URL.encode(Arrays.copyOfRange(pub, 1, 33)),
                Base64URL.encode(Arrays.copyOfRange(pub, 33, 65))).d(Base64URL.encode(priv)).build();
        this.publicKeyB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(pub);
    }

    public String publicKey() {
        return publicKeyB64;
    }

    /** {@code Authorization} header value for a push service endpoint. */
    public String vapidHeader(String endpoint, String subject, Instant now) {
        try {
            URI uri = URI.create(endpoint);
            String audience = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(),
                    new JWTClaimsSet.Builder().audience(audience).subject(subject)
                            .expirationTime(Date.from(now.plus(Duration.ofHours(12)))).build());
            jwt.sign(new ECDSASigner(vapid));
            return "vapid t=" + jwt.serialize() + ", k=" + publicKeyB64;
        } catch (Exception e) {
            throw new IllegalStateException("Couldn't sign the VAPID token");
        }
    }

    /** Encrypts {@code payload} for a browser subscription ({@code p256dh}, {@code auth}: base64url). */
    public static byte[] encrypt(byte[] payload, String p256dh, String auth) {
        try {
            byte[] uaPublic = b64(p256dh);
            byte[] authSecret = b64(auth);
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair ephemeral = gen.generateKeyPair();
            byte[] asPublic = encodePoint((ECPublicKey) ephemeral.getPublic());
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            return encrypt(payload, uaPublic, authSecret, ephemeral, asPublic, salt);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Couldn't encrypt the push message");
        }
    }

    static byte[] encrypt(byte[] payload, byte[] uaPublic, byte[] authSecret, KeyPair ephemeral, byte[] asPublic,
            byte[] salt) throws GeneralSecurityException {
        if (payload.length > RECORD_SIZE - 17 - 86) {
            throw new IllegalArgumentException("Push payload too large");
        }
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(ephemeral.getPrivate());
        ka.doPhase(decodePoint(uaPublic), true);
        byte[] ecdhSecret = ka.generateSecret();

        byte[] prkKey = hmac(authSecret, ecdhSecret);
        byte[] keyInfo = concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] {0}, uaPublic, asPublic);
        byte[] ikm = Arrays.copyOf(hmac(prkKey, concat(keyInfo, new byte[] {1})), 32);
        byte[] prk = hmac(salt, ikm);
        byte[] cek = Arrays.copyOf(hmac(prk, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII),
                new byte[] {0, 1})), 16);
        byte[] nonce = Arrays.copyOf(hmac(prk, concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII),
                new byte[] {0, 1})), 12);

        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] ciphertext = aes.doFinal(concat(payload, new byte[] {2})); // 0x02: last-record delimiter

        ByteBuffer header = ByteBuffer.allocate(16 + 4 + 1 + asPublic.length);
        header.put(salt).putInt(RECORD_SIZE).put((byte) asPublic.length).put(asPublic);
        return concat(header.array(), ciphertext);
    }

    static byte[] encodePoint(ECPublicKey key) {
        byte[] x = unsigned(key.getW().getAffineX());
        byte[] y = unsigned(key.getW().getAffineY());
        return concat(new byte[] {4}, x, y);
    }

    static ECPublicKey decodePoint(byte[] point) throws GeneralSecurityException {
        if (point.length != 65 || point[0] != 4) {
            throw new GeneralSecurityException("Not an uncompressed P-256 point");
        }
        ECPoint w = new ECPoint(new BigInteger(1, Arrays.copyOfRange(point, 1, 33)),
                new BigInteger(1, Arrays.copyOfRange(point, 33, 65)));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(w, P256));
    }

    static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        return out.toByteArray();
    }

    private static byte[] unsigned(BigInteger v) {
        byte[] raw = v.toByteArray();
        byte[] out = new byte[32];
        int len = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - len, out, 32 - len, len);
        return out;
    }

    static byte[] b64(String s) {
        return Base64.getUrlDecoder().decode(s.strip().replace('+', '-').replace('/', '_').replace("=", ""));
    }

    private static ECParameterSpec p256() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            return ((ECPublicKey) gen.generateKeyPair().getPublic()).getParams();
        } catch (GeneralSecurityException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
