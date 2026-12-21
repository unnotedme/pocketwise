package com.pocketwise.notification.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

    static final String TEST_PUBLIC = "BOZNyTgUMVNhMEjJgvUEHyNX2lbwvBY0rz7w4BWIRREjPI1pEIsahFsZfLtj2KcyxD_hDhjfbezYP4WnrhxyT0k";
    static final String TEST_PRIVATE = "TWWhsuBU-d4T0R7Y_7v9AFqXAsqwZGqDfMZeBUrz2K8";

    static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static PrivateKey privateKey(byte[] d) throws Exception {
        return KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, d), WebPushCrypto.P256));
    }

    /** What a browser does on receipt (RFC 8291 section 3.4 / RFC 8188). */
    static byte[] decrypt(byte[] body, KeyPair ua, byte[] auth) throws Exception {
        ByteBuffer in = ByteBuffer.wrap(body);
        byte[] salt = new byte[16];
        in.get(salt);
        int rs = in.getInt();
        assertThat(rs).isEqualTo(4096);
        byte[] asPublic = new byte[in.get()];
        in.get(asPublic);
        byte[] ciphertext = new byte[in.remaining()];
        in.get(ciphertext);
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(ua.getPrivate());
        ka.doPhase(WebPushCrypto.decodePoint(asPublic), true);
        byte[] uaPublic = WebPushCrypto.encodePoint((ECPublicKey) ua.getPublic());
        byte[] prkKey = WebPushCrypto.hmac(auth, ka.generateSecret());
        byte[] info = WebPushCrypto.concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] {0}, uaPublic,
                asPublic, new byte[] {1});
        byte[] ikm = Arrays.copyOf(WebPushCrypto.hmac(prkKey, info), 32);
        byte[] prk = WebPushCrypto.hmac(salt, ikm);
        byte[] cek = Arrays.copyOf(WebPushCrypto.hmac(prk, WebPushCrypto.concat(
                "Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[] {0, 1})), 16);
        byte[] nonce = Arrays.copyOf(WebPushCrypto.hmac(prk, WebPushCrypto.concat(
                "Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[] {0, 1})), 12);
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] padded = aes.doFinal(ciphertext);
        int end = padded.length - 1;
        while (padded[end] == 0) end--;
        assertThat(padded[end]).isEqualTo((byte) 2);
        return Arrays.copyOf(padded, end);
    }

    @Test
    void browserCanDecryptWhatWeSend() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair ua = gen.generateKeyPair();
        byte[] auth = new byte[16];
        new java.security.SecureRandom().nextBytes(auth);
        byte[] message = "{\"title\":\"Hydro is due tomorrow\"}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPushCrypto.encrypt(message, b64(WebPushCrypto.encodePoint((ECPublicKey) ua.getPublic())), b64(auth));

        assertThat(decrypt(body, ua, auth)).isEqualTo(message);
        // A fresh key and salt every time.
        assertThat(WebPushCrypto.encrypt(message, b64(WebPushCrypto.encodePoint((ECPublicKey) ua.getPublic())), b64(auth)))
                .isNotEqualTo(body);
    }

    /** RFC 8291 Appendix A: fixed keys and salt give the exact published message. */
    @Test
    void matchesTheRfc8291Example() throws Exception {
        byte[] asPublic = WebPushCrypto.b64("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        KeyPair as = new KeyPair(WebPushCrypto.decodePoint(asPublic),
                privateKey(WebPushCrypto.b64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")));
        byte[] uaPublic = WebPushCrypto.b64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] body = WebPushCrypto.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
                uaPublic, WebPushCrypto.b64("BTBZMqHH6r4Tts7J_aSIgg"), as, asPublic,
                WebPushCrypto.b64("DGv6ra1nlYgDCS1FRnbzlw"));
        assertThat(b64(body)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
    }

    @Test
    void vapidTokenIsSignedForThePushServiceOrigin() throws Exception {
        WebPushCrypto crypto = new WebPushCrypto(TEST_PUBLIC, TEST_PRIVATE);
        String header = crypto.vapidHeader("https://fcm.googleapis.com/fcm/send/abc", "mailto:tests@pocketwise.local",
                Instant.parse("2026-12-20T12:00:00Z"));
        assertThat(header).startsWith("vapid t=").endsWith(", k=" + TEST_PUBLIC);
        SignedJWT jwt = SignedJWT.parse(header.substring(8, header.indexOf(", k=")));
        ECPublicKey pub = WebPushCrypto.decodePoint(WebPushCrypto.b64(TEST_PUBLIC));
        assertThat(jwt.verify(new ECDSAVerifier(pub))).isTrue(); // the configured key pair belongs together
        assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("https://fcm.googleapis.com");
        assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo("mailto:tests@pocketwise.local");
        assertThat(jwt.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(Instant.parse("2026-12-21T00:00:00Z"));
    }

    @Test
    void rejectsMalformedKeys() {
        assertThatThrownBy(() -> new WebPushCrypto("AAAA", TEST_PRIVATE)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> WebPushCrypto.encrypt(new byte[10], "AAAA", "c2VjcmV0"))
                .isInstanceOf(IllegalStateException.class);
    }
}
