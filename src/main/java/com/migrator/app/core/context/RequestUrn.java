package com.migrator.app.core.context;

import org.slf4j.MDC;

import java.util.Map;
import java.util.UUID;

public final class RequestUrn {

    /** Also usable as {@code %X{urn}} in a logback pattern. */
    public static final String MDC_KEY = "urn";

    private static final String ABSENT = "-";

    private RequestUrn() {
    }

    /** Never null, so a log line off the request path still formats. */
    public static String get() {
        String urn = MDC.get(MDC_KEY);
        return urn != null ? urn : ABSENT;
    }

    public static void set(String urn) {
        MDC.put(MDC_KEY, urn);
    }

    public static void clear() {
        MDC.remove(MDC_KEY);
    }

    /**
     * A generated id for a request that arrived without one. Whitelisted endpoints (login, the
     * health probes) are not required to send a URN, and their log lines are worth correlating
     * anyway.
     */
    public static String generate() {
        return UUID.randomUUID().toString();
    }

    /** The whole MDC of the calling thread, to be handed to a worker. May be null. */
    public static Map<String, String> capture() {
        return MDC.getCopyOfContextMap();
    }

    public static void restore(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
            return;
        }
        MDC.setContextMap(context);
    }
}
