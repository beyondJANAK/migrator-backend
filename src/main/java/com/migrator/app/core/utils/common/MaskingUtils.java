package com.migrator.app.core.utils.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class MaskingUtils {
    private MaskingUtils() {
    }

    /** Stable across runs and columns; binary values are hashed by content, not their display label. */
    public static String hash(Object value) {
        byte[] bytes = value instanceof byte[] binary
                ? binary : String.valueOf(value).getBytes(StandardCharsets.UTF_8);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public static String fakeName(Object value) {
        return "Person " + hash(value).substring(0, 24);
    }

    public static String fakeEmail(Object value) {
        return "person." + hash(value).substring(0, 32) + "@example.invalid";
    }
}
