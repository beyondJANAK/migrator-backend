package com.migrator.app.constants;

import com.migrator.app.core.constants.GlobalApiConstants;

/**
 * URL constants, one nested class per resource (BACKEND_PROJECT_PATTERN.md §28). Controllers never
 * carry string literals.
 */
public class ApiConstants extends GlobalApiConstants {

    public static class Auth {
        public static final String AUTH_URL = API_VERSION + "/auth";
        public static final String LOGIN = "/login";
        public static final String LOGOUT = "/logout";
        public static final String REFRESH_TOKEN = "/refresh-token";
    }

    public static class Init {
        public static final String INIT_URL = API_VERSION + "/init";
        public static final String PROJECT = "/projects/{projectId}";
    }

    public static class User {
        public static final String USERS_URL = API_VERSION + "/users";
        public static final String RESET_PASSWORD = "/reset-password";
    }

    public static class Role {
        public static final String ROLES_URL = API_VERSION + "/roles";
        public static final String LIST = "/list";
        public static final String MODULES = "/modules";
        public static final String ASSIGN = "/assign";
    }
}
