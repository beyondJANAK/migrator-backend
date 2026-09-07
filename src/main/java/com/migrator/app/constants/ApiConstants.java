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

    /**
     * Preflight, dry run and mapping preview (slice 7). Nested under the project like everything
     * else that touches its connections; the profile is in the path because all three are questions
     * asked <em>about</em> a profile.
     */
    public static class Migration {
        public static final String MIGRATIONS_URL = API_VERSION + "/projects/{projectId}/migrations";
        public static final String PREFLIGHT = "/profiles/{profileId}/preflight";
        public static final String DRY_RUN = "/profiles/{profileId}/dry-run";
        public static final String PREVIEW = "/profiles/{profileId}/tables/{tableMappingId}/preview";

        // --- slice 8, runs that really happen ---------------------------------------------------
        public static final String START = "/profiles/{profileId}/start";
        public static final String RUNS = "/runs";
        public static final String RUN = "/runs/{runId}";
        public static final String PAUSE = "/runs/{runId}/pause";
        public static final String RESUME = "/runs/{runId}/resume";
        public static final String CANCEL = "/runs/{runId}/cancel";
        public static final String RELEASE_ID_MAP = "/runs/{runId}/release-identity-map";

        // --- slice 16, undoing a run -------------------------------------------------------------
        /** What a rollback would delete. A read; safe to call on a run that cannot be rolled back. */
        public static final String ROLLBACK_PREVIEW = "/runs/{runId}/rollback/preview";
        /** The delete itself. The only irreversible operation in the platform. */
        public static final String ROLLBACK = "/runs/{runId}/rollback";
    }

    /**
     * The failed-record queue (slice 9). Nested under one run rather than under the project: a
     * failed record is only meaningful beside the attempt that produced it, and retrying one resolves
     * its foreign keys through that run's identity map.
     */
    public static class FailedRecord {
        public static final String FAILED_RECORDS_URL =
                API_VERSION + "/projects/{projectId}/migrations/runs/{runId}/failed-records";
        public static final String SUMMARY = "/summary";
        public static final String RECORD = "/{recordId}";
        public static final String CORRECT = "/{recordId}/correct";
        public static final String RETRY = "/retry";
        public static final String DISCARD = "/discard";
        public static final String REOPEN = "/reopen";
        public static final String EXPORT = "/export";
        public static final String IMPORT = "/import";
    }

    /**
     * Excel → PostgreSQL import, the upload half (slice 11).
     *
     * <p>There is deliberately no "run" endpoint. A workbook is a source kind on an ordinary
     * migration profile, so everything after the upload goes through the migration endpoints that
     * already exist.</p>
     */
    public static class ExcelImport {
        public static final String EXCEL_URL = API_VERSION + "/projects/{projectId}/excel-sources";
        public static final String SOURCE = "/{sourceId}";
        public static final String PREVIEW = "/{sourceId}/sheets/{sheetName}/preview";
    }

    /**
     * What this system calls itself — name, logo, address (slice 12).
     *
     * <p>Readable by anyone signed in, because the sidebar renders it on every page and every
     * report export carries it; writable only with {@code SETTINGS:UPDATE}.</p>
     */
    public static class Settings {
        public static final String METADATA_URL = API_VERSION + "/system-metadata";
        public static final String LOGO = "/logo";
    }

    /**
     * Reports (slice 12).
     *
     * <p>Every report returns <b>data</b>. There is no PDF endpoint: the screen that displays a
     * report is what prints it, so there is one layout rather than a server-side rendering kept in
     * step with the browser's by hand. Excel is served here because it is a grid rather than a
     * rendering, and the writer already exists.</p>
     */
    public static class Report {
        public static final String REPORTS_URL = API_VERSION + "/projects/{projectId}/reports";
        public static final String SUMMARY = "/runs/{runId}/summary";
        public static final String FAILURES = "/runs/{runId}/failures";
        public static final String PERFORMANCE = "/runs/{runId}/performance";
        public static final String RETRIES = "/runs/{runId}/retries";
        public static final String RECONCILIATION = "/runs/{runId}/reconciliation";
        /** GET, so the browser downloads it the ordinary way. {@code type} picks the report. */
        public static final String EXPORT = "/runs/{runId}/export";
    }

    /**
     * Migration history (slice 10). Not nested under a project: history is asked across projects,
     * and a path that required one first could not express the question.
     */
    public static class History {
        public static final String HISTORY_URL = API_VERSION + "/history";
        public static final String STATS = "/stats";
        public static final String PROJECTS = "/projects";
        public static final String PROFILES = "/profiles";
    }

    /**
     * The dashboard (slice 13). One GET returning the whole screen: the four aggregates on it are
     * always rendered together and have to describe the same instant.
     */
    public static class Dashboard {
        public static final String DASHBOARD_URL = API_VERSION + "/dashboard";
    }

    /**
     * Notifications (slice 14). Not gated on a module permission: a notification names exactly one
     * recipient, so the only question is whether the caller is them - answered from the session.
     */
    public static class Notification {
        public static final String NOTIFICATIONS_URL = API_VERSION + "/notifications";
        /** The bell: unread count plus the most recent few, in one read. */
        public static final String SUMMARY = "/summary";
        public static final String READ = "/read";
        public static final String READ_ALL = "/read-all";
        public static final String DISMISS = "/{id}/dismiss";
    }

    /**
     * The audit trail (slice 15). Reads only - {@code audit_logs} is immutable by database trigger,
     * so there is no write endpoint to offer.
     */
    public static class Audit {
        public static final String AUDIT_URL = API_VERSION + "/audit-logs";
        public static final String DETAIL = "/{id}";
        public static final String TABLES = "/tables";
        public static final String ACTORS = "/actors";
    }

    public static class Role {
        public static final String ROLES_URL = API_VERSION + "/roles";
        public static final String LIST = "/list";
        public static final String PAGE = "/page";
        public static final String MODULES = "/modules";
        public static final String ASSIGN = "/assign";
    }
}
