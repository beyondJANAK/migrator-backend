package com.migrator.app.core.constants;

public class GlobalAppConstants {

    public static final String HEADER_NAME_URN = "URN";
    public static final String HEADER_NAME_DEVICE_ID = "deviceId";
    public static final String NOT_NULL = "NotNull";
    public static final String NOT_BLANK = "NotBlank";
    public static final String NOT_EMPTY = "NotEmpty";
    public static final String REQUEST = "request received";

    public static final String[] WHITELISTED_URLS = {
            "/api/v1/auth/**",
            "/ws/**",
            "/actuator/**",
            "/error"
    };
}
