package com.migrator.app.common.constants;

public class GlobalApiConstants {
    public static final String API_VERSION = "/api/v1";
    public static final String PUBLIC = "/public";

    public static class Generic {
        public static final String FETCH_BY_ID = "/{id}";
        public static final String PAGE = "/page";
        public static final String DROPDOWN = "/dropdown";
        public static final String UPDATE = FETCH_BY_ID + "/update";
        public static final String TOGGLE = FETCH_BY_ID + "/toggle";
        public static final String DELETE = FETCH_BY_ID + "/delete";
    }
}
