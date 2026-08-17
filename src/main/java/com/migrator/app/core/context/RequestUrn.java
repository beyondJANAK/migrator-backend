package com.migrator.app.core.context;

import org.slf4j.MDC;

import java.util.Map;
import java.util.UUID;

/**
 * The per-request trace id, held in the logging MDC so nothing has to carry it by hand.
 *
 * <p>It used to be a {@code String urn} parameter threaded from a {@code @RequestHeader} on every
 * controller method down through every service method, purely so {@code LOG} could print it. That
 * put a logging concern in the signature of every piece of business logic, and it only ever
 * travelled as far as someone remembered to pass it. Here the filter puts it in once per request
 * and {@link com.migrator.app.core.utils.common.LOG} reads it back, so the parameter disappears
 * and the value cannot be dropped halfway down a call chain.</p>
 *
 * <p>MDC is thread-local, so work handed to another thread must carry it across explicitly - see
 * {@link #capture()} / {@link #restore(Map)}, which the migration executor uses.</p>
 */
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
