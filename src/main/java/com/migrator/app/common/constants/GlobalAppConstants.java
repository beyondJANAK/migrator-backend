package com.migrator.app.common.constants;

public class GlobalAppConstants {

    public static final String HEADER_NAME_URN = "URN";
    public static final String NOT_NULL = "NotNull";
    public static final String NOT_BLANK = "NotBlank";
    public static final String NOT_EMPTY = "NotEmpty";
    public static final String REQUEST = "request received";

    /**
     * Public paths - permitAll in SecurityConfig AND excluded from AuthInterceptor.
     * Slice 0 only needs the auth endpoints; grow this list with a comment per entry
     * as new public endpoints are added (BACKEND_PROJECT_PATTERN.md §22.2).
     */
    public static final String[] WHITELISTED_URLS = {
            "/api/v1/auth/**",   // login/refresh/logout - no token exists yet at this point
            "/ws/**",            // STOMP handshake - authenticated by its own mechanism later
            "/actuator/**",
            "/error"
    };
}
