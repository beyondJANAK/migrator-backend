package com.migrator.app.common.crypto;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-GCM encrypt/decrypt for database connection passwords (Project_Requirement.md §4, §22).
 * No reference implementation exists for this in the source codebase - it's new for this
 * project (see the architecture plan's callout #2).
 *
 * <p>Key comes from APP_ENCRYPTION_KEY (base64, must decode to exactly 32 bytes for AES-256).
 * Fails fast on startup in non-test profiles if the key is missing or the wrong length, so a
 * misconfigured deployment never silently stores plaintext-adjacent garbage.</p>
 */
@Slf4j
@Component
public class CredentialEncryptionUtil {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int REQUIRED_KEY_BYTES = 32; // AES-256

    private final String rawKey;
    private final Environment environment;
    private SecretKey secretKey;

    public CredentialEncryptionUtil(@Value("${app.encryption-key:}") String rawKey, Environment environment) {
        this.rawKey = rawKey;
        this.environment = environment;
    }

    @PostConstruct
    public void init() {
        boolean isTestProfile = environment.matchesProfiles("test");
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(rawKey == null ? "" : rawKey);
        } catch (IllegalArgumentException e) {
            decoded = new byte[0];
        }

        if (decoded.length != REQUIRED_KEY_BYTES) {
            String message = "APP_ENCRYPTION_KEY must be a base64-encoded 32-byte (AES-256) key; got "
                    + decoded.length + " bytes.";
            if (isTestProfile) {
                log.warn("{} Using a generated in-memory key because the 'test' profile is active.", message);
                decoded = new byte[REQUIRED_KEY_BYTES];
                new SecureRandom().nextBytes(decoded);
            } else {
                throw new IllegalStateException(message);
            }
        }
        this.secretKey = new SecretKeySpec(decoded, "AES");
    }

    public String encrypt(String plainText) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encrypt credential", e);
        }
    }

    public String decrypt(String encoded) {
        try {
            byte[] combined = Base64.getDecoder().decode(encoded);
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            byte[] cipherText = new byte[combined.length - GCM_IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, iv.length);
            System.arraycopy(combined, iv.length, cipherText, 0, cipherText.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plainText = cipher.doFinal(cipherText);
            return new String(plainText, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt credential", e);
        }
    }
}
