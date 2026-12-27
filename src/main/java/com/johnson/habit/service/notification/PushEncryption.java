package com.johnson.habit.service.notification;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.Arrays;
import java.util.Base64;

/**
 * Encrypts a message so only the subscribed browser can read it (RFC 8291). Uses the JDK's own
 * primitives and is checked against the example in the RFC.
 */
final class PushEncryption {
    private static final int RECORD_SIZE = 4096;
    private static final ECParameterSpec P256 = p256();

    private PushEncryption() {
    }

    static byte[] encrypt(byte[] message, String browserKey, String authSecret) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            return encrypt(message, browserKey, authSecret, generator.generateKeyPair(), salt);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The key pair and salt must be new for every message. Only tests pass their own. */
    static byte[] encrypt(byte[] message, String browserKey, String authSecret, KeyPair ours, byte[] salt)
            throws GeneralSecurityException {
        byte[] browserPoint = Base64.getUrlDecoder().decode(browserKey);
        byte[] ourPoint = encode((ECPublicKey) ours.getPublic());

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ours.getPrivate());
        agreement.doPhase(publicKey(browserKey), true);

        byte[] prkKey = hmac(Base64.getUrlDecoder().decode(authSecret), agreement.generateSecret());
        byte[] ikm = hmac(prkKey, join(ascii("WebPush: info\0"), browserPoint, ourPoint, new byte[]{1}));
        byte[] prk = hmac(salt, ikm);
        byte[] key = Arrays.copyOf(hmac(prk, join(ascii("Content-Encoding: aes128gcm\0"), new byte[]{1})), 16);
        byte[] nonce = Arrays.copyOf(hmac(prk, join(ascii("Content-Encoding: nonce\0"), new byte[]{1})), 12);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        byte[] encrypted = cipher.doFinal(join(message, new byte[]{2})); // 2 marks the last record

        byte[] header = ByteBuffer.allocate(21).put(salt).putInt(RECORD_SIZE).put((byte) ourPoint.length).array();
        return join(header, ourPoint, encrypted);
    }

    /** A new VAPID key pair in the usual text form: public key, private key. */
    static String[] newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair pair = generator.generateKeyPair();
            Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
            return new String[]{base64.encodeToString(encode((ECPublicKey) pair.getPublic())),
                    base64.encodeToString(fixed(((ECPrivateKey) pair.getPrivate()).getS()))};
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads an uncompressed P-256 point and checks that it really is on the curve. */
    static ECPublicKey publicKey(String base64) {
        byte[] point = Base64.getUrlDecoder().decode(base64);
        if (point.length != 65 || point[0] != 4) throw new IllegalArgumentException("Not a P-256 public key");
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 33, 65));
        BigInteger p = ((ECFieldFp) P256.getCurve().getField()).getP();
        BigInteger right = x.pow(3).add(P256.getCurve().getA().multiply(x)).add(P256.getCurve().getB()).mod(p);
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 || !y.pow(2).mod(p).equals(right)) {
            throw new IllegalArgumentException("Not a P-256 public key");
        }
        try {
            return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), P256));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static ECPrivateKey privateKey(String base64) {
        try {
            BigInteger value = new BigInteger(1, Base64.getUrlDecoder().decode(base64));
            return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(value, P256));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static byte[] encode(ECPublicKey key) {
        return join(new byte[]{4}, fixed(key.getW().getAffineX()), fixed(key.getW().getAffineY()));
    }

    private static byte[] fixed(BigInteger value) {
        byte[] bytes = value.toByteArray();
        byte[] result = new byte[32];
        int length = Math.min(bytes.length, 32);
        System.arraycopy(bytes, bytes.length - length, result, 32 - length, length);
        return result;
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    private static ECParameterSpec p256() {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            return parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
