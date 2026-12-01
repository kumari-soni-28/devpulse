package com.devpulse.security;

import com.devpulse.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts and decrypts sensitive external OAuth tokens using AES-256-GCM.
 * Uses a dedicated GITHUB_TOKEN_ENCRYPTION_KEY while preserving backward-compatible
 * decryption for tokens previously encrypted under the legacy JWT-derived key.
 */
@Component
public class TokenEncryptionService {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SecretKey primaryKey;
    private final SecretKey legacyKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public TokenEncryptionService(AppProperties appProperties) {
        String jwtSecret = appProperties.getSecurity().getJwt().getSecret();
        String dedicatedKey = appProperties.getGithub().getTokenEncryptionKey();
        this.legacyKey = StringUtils.hasText(jwtSecret) ? deriveAesKey(jwtSecret) : null;
        if (StringUtils.hasText(dedicatedKey)) {
            this.primaryKey = deriveAesKey(dedicatedKey);
        } else if (this.legacyKey != null) {
            this.primaryKey = this.legacyKey;
        } else {
            throw new IllegalStateException("Either app.github.token-encryption-key or app.security.jwt.secret must be configured");
        }
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, primaryKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + ciphertext.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt token", ex);
        }
    }

    public String decrypt(String encoded) {
        try {
            return decryptWithKey(encoded, primaryKey);
        } catch (Exception primaryEx) {
            if (legacyKey != null && !primaryKey.equals(legacyKey)) {
                try {
                    return decryptWithKey(encoded, legacyKey);
                } catch (Exception ignored) {
                    // Fall through to throw contextual failure
                }
            }
            throw new IllegalStateException("Failed to decrypt token", primaryEx);
        }
    }

    private String decryptWithKey(String encoded, SecretKey key) throws Exception {
        byte[] decoded = Base64.getDecoder().decode(encoded);
        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        byte[] iv = new byte[IV_LENGTH_BYTES];
        buffer.get(iv);
        byte[] ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private SecretKey deriveAesKey(String rawSecret) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = digest.digest(rawSecret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize token encryption key", ex);
        }
    }
}
