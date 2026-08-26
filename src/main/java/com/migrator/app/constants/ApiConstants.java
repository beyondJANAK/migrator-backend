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
    }

    public static class User {
        public static final String USERS_URL = API_VERSION + "/users";
        public static final String RESET_PASSWORD = "/reset-password";
    }

    public static class Project {
        public static final String PROJECTS_URL = API_VERSION + "/projects";
        public static final String ARCHIVE = "/{id}/archive";
        public static final String PICKER = "/picker";
        public static final String MEMBERS = "/{id}/members";
        public static final String REMOVE_MEMBER = "/{id}/members/{userId}/remove";
    }

    /** Environments are always addressed inside their project - there is no global list. */
    public static class Environment {
        public static final String ENVIRONMENTS_URL = API_VERSION + "/projects/{projectId}/environments";
        public static final String REORDER = "/reorder";
        /** Paginated, searchable feed for the environment switcher. */
        public static final String PICKER = "/picker";
    }

    /** Connections live inside a project, and belong to one of its environments. */
    public static class Connection {
        public static final String CONNECTIONS_URL = API_VERSION + "/projects/{projectId}/connections";
        public static final String TEST = "/test";
        public static final String TABLES = "/{id}/tables";
        public static final String COLUMNS = "/{id}/columns";
    }

    /** The SQL console runs against one of the project's connections, so it lives inside it too. */
    public static class Console {
        public static final String CONSOLE_URL = API_VERSION + "/projects/{projectId}/console";
        public static final String EXECUTE = "/execute";
        public static final String TABS = "/tabs";
        public static final String DELETE_TAB = "/tabs/{id}/delete";
        public static final String REORDER_TABS = "/tabs/reorder";
        public static final String HISTORY = "/history";
    }

    /**
     * Migration profiles, and the table/column mappings nested inside them. The schema endpoints
     * are deliberately re-exposed here rather than borrowed from {@link Connection}: building a
     * profile must not require holding CONNECTIONS:VIEW.
     */
    public static class Profile {
        public static final String PROFILES_URL = API_VERSION + "/projects/{projectId}/profiles";
        public static final String DUPLICATE = "/{id}/duplicate";
        public static final String SOURCE_TABLES = "/{id}/source-tables";
        public static final String SOURCE_COLUMNS = "/{id}/source-columns";
        public static final String DESTINATION_TABLES = "/{id}/destination-tables";
        public static final String DESTINATION_COLUMNS = "/{id}/destination-columns";
        public static final String TABLE_MAPPINGS = "/{id}/tables";
        public static final String SUGGEST_TABLE_MAPPINGS = "/{id}/tables/suggest";
        public static final String DELETE_TABLE_MAPPING = "/{id}/tables/{tableMappingId}/delete";
        public static final String COLUMN_MAPPINGS = "/{id}/tables/{tableMappingId}/columns";
        public static final String SUGGEST_COLUMN_MAPPINGS = "/{id}/tables/{tableMappingId}/columns/suggest";
    }

    public static class Role {
        public static final String ROLES_URL = API_VERSION + "/roles";
        public static final String LIST = "/list";
        public static final String PAGE = "/page";
        public static final String MODULES = "/modules";
        public static final String ASSIGN = "/assign";
    }
}
