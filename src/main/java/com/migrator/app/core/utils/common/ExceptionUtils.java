package com.migrator.app.core.utils.common;

public final class ExceptionUtils {
    private ExceptionUtils() {}

    public static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        return cause.getMessage() == null ? error.toString() : cause.getMessage();
    }
}
