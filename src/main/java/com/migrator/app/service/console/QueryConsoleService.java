package com.migrator.app.service.console;

import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.console.QueryExecReq;
import com.migrator.app.dto.req.console.QueryHistoryFilterReq;
import com.migrator.app.dto.res.console.QueryExecRes;
import com.migrator.app.dto.res.console.QueryHistoryRes;
import com.migrator.app.dto.res.console.StatementResultRes;
import com.migrator.app.dto.res.console.StatementWarningRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.console.QueryHistory;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.enums.console.StatementKind;
import com.migrator.app.mapper.console.QueryConsoleMapper;
import com.migrator.app.repo.console.QueryHistoryRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.service.connection.ConnectionService;
import com.migrator.app.service.connection.DynamicDataSourceService;
import com.migrator.app.service.console.SqlStatementAnalyzer.ParsedStatement;
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Runs ad-hoc SQL against a project's databases - the console screen.
 *
 * <p>This is the one place in the app where a user's text reaches a database unparameterised, so
 * the design starts from what stops it being reckless rather than from what makes it work:</p>
 *
 * <ol>
 *   <li><b>Which database.</b> Only through {@link ConnectionService#requireUsableConnection},
 *       which is what enforces that the connection is in this project, in an environment the
 *       caller is assigned to, and enabled. A console cannot reach a database its user could not
 *       already see on the connections screen.</li>
 *   <li><b>Which statements.</b> Every statement is classified and checked separately against the
 *       caller's grants on {@code SQL_CONSOLE}. VIEW is a read-only console; DELETE is needed to
 *       run a DROP. A script is refused whole if any statement in it is not allowed - a partly
 *       executed script is worse than a rejected one.</li>
 *   <li><b>Which are worth stopping for.</b> An UPDATE or DELETE with no WHERE, a TRUNCATE, a DROP,
 *       or anything unrecognised comes back as a refusal listing what it would do. Only a second,
 *       explicitly confirmed request runs it.</li>
 *   <li><b>How much it can cost.</b> Reads are capped at a row limit and every statement at a
 *       query timeout, so neither a careless {@code select *} nor a lock wait can hold a request
 *       thread or fill a browser tab.</li>
 * </ol>
 *
 * <p>Statements run one at a time on a single pooled connection with autocommit on, which is what
 * makes an explicit {@code BEGIN} in the script behave the way it would in any other client. If one
 * fails, the rest are abandoned and the response reports exactly how far it got - the statements
 * before it have already committed, and pretending otherwise would be a lie the user acts on.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QueryConsoleService {

    /** Enough to read, small enough that nobody pulls a table into a browser by reflex. */
    private static final int DEFAULT_MAX_ROWS = 200;
    private static final int MAX_ROWS_CEILING = 5_000;

    /** A console request holds a servlet thread, so a query that hangs has to be cut off. */
    private static final int QUERY_TIMEOUT_SECONDS = 30;

    /** Long enough for any real statement; the column is bounded and history is not the editor. */
    private static final int HISTORY_SQL_LIMIT = 10_000;
    private static final int HISTORY_ERROR_LIMIT = 1_000;

    /** Binary columns are shown as a short hex preview - a console is not a blob viewer. */
    private static final int BINARY_PREVIEW_BYTES = 32;

    private final SqlStatementAnalyzer sqlStatementAnalyzer;
    private final ProjectAccess projectAccess;
    private final ConnectionService connectionService;
    private final DynamicDataSourceService dynamicDataSourceService;
    private final QueryHistoryRepository queryHistoryRepository;
    private final EnvironmentRepository environmentRepository;
    private final QueryConsoleMapper queryConsoleMapper;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Runs a script, or refuses it and says why. */
    public QueryExecRes execute(Long projectId, QueryExecReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);

        DbConnection connection = connectionService.requireUsableConnection(projectId, req.getConnectionId());
        List<ParsedStatement> statements = sqlStatementAnalyzer.analyze(req.getSql());
        if (statements.isEmpty()) {
            throw new BadRequestException("There is nothing to run.");
        }

        assertNothingProhibited(statements);
        assertConnectionWritable(connection, statements);
        assertAllowed(projectId, statements);

        boolean production = isProduction(connection);
        List<StatementWarningRes> warnings = statements.stream()
                // Against production, every write is worth stopping on - not only the ones whose
                // shape is careless. The dangerous statement there is the correct one aimed at the
                // wrong database, and it looks exactly like the one somebody meant to run.
                .filter(statement -> statement.unguarded()
                        || (production && statement.kind() != StatementKind.READ
                                       && statement.kind() != StatementKind.SESSION))
                .map(statement -> toWarning(statement, production))
                .toList();
        if (!warnings.isEmpty() && !req.isConfirmed()) {
            return QueryExecRes.builder()
                    .confirmationRequired(true)
                    .warnings(warnings)
                    .results(List.of())
                    .success(false)
                    .elapsedMs(0)
                    .build();
        }

        return run(projectId, connection, statements, rowLimit(req.getMaxRows()));
    }

    /** The caller's own past statements, newest first. */
    public PaginatedRes<QueryHistoryRes> listHistory(Long projectId, QueryHistoryFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return PaginatedResHandler.getPaginatedData(queryConsoleMapper.getHistory(
                projectId, authenticatedUser.getId(), req.getConnectionId(),
                req.isFailedOnly(), req.getSearchValue(), req.getPagination()));
    }

    /**
     * Refuses statements that administer the server rather than its data, before any permission is
     * even consulted - there is no grant in this application that is supposed to mean "may create
     * database accounts" (see {@code SqlStatementAnalyzer.PROHIBITED_PHRASES}).
     */
    private void assertNothingProhibited(List<ParsedStatement> statements) {
        for (ParsedStatement statement : statements) {
            if (statement.prohibited()) {
                throw new BadRequestException(
                        "This console does not run server administration statements: %s"
                                .formatted(statement.preview()));
            }
        }
    }

    /**
     * Refuses to write through a connection marked read-only.
     *
     * <p>Checked here rather than left to the database because the credential very often <i>can</i>
     * write - a migration tool is usually handed an account that can do everything, and the flag on
     * the connection is how someone records that a particular database is nonetheless not ours to
     * change. It is not a permission and no grant lifts it; the fix is to edit the connection,
     * which is a deliberate act that leaves an audit trail of its own.</p>
     */
    private void assertConnectionWritable(DbConnection connection, List<ParsedStatement> statements) {
        if (connection.getAccessMode().allowsWrites()) {
            return;
        }
        for (ParsedStatement statement : statements) {
            StatementKind kind = statement.kind();
            if (kind != StatementKind.READ && kind != StatementKind.SESSION) {
                throw new BadRequestException(
                        "This connection is read-only, so a %s statement cannot be run through it: %s"
                                .formatted(kind.getLabel().toLowerCase(), statement.preview()));
            }
        }
    }

    /** True when the connection's environment is marked production. */
    private boolean isProduction(DbConnection connection) {
        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, connection.getEnvironmentId());
        return environment != null && environment.isProduction();
    }

    /**
     * Refuses the whole script unless every statement in it is permitted.
     *
     * <p>Checked up front rather than as each statement is reached: stopping halfway through a
     * script because statement four needed a grant the caller lacks would leave the database in a
     * state nobody asked for, having already run one through three.</p>
     */
    private void assertAllowed(Long projectId, List<ParsedStatement> statements) {
        Long userId = authenticatedUser.getId();
        for (ParsedStatement statement : statements) {
            StatementKind kind = statement.kind();
            if (kind == StatementKind.OTHER) {
                for (com.migrator.app.enums.rbac.PermissionAction action : com.migrator.app.enums.rbac.PermissionAction.values()) {
                    if (!permissionService.hasPermission(userId, ModuleCode.SQL_CONSOLE.code(), action)) {
                        throw new AccessDeniedException("Unclassified or mixed SQL requires every console permission.");
                    }
                }
            }
            // The module grant only. Reaching this project at all was settled before the request
            // got here, by ProjectAccess at the top of this service's entry points.
            if (!permissionService.hasPermission(userId, ModuleCode.SQL_CONSOLE.code(),
                    kind.getRequiredAction())) {
                throw new AccessDeniedException(
                        "You do not have permission to run a %s statement in this project."
                                .formatted(kind.getLabel().toLowerCase()));
            }
        }
    }

    private QueryExecRes run(Long projectId, DbConnection connection,
                             List<ParsedStatement> statements, int maxRows) {
        long startedAt = System.currentTimeMillis();
        List<StatementResultRes> results = new ArrayList<>();
        List<QueryHistory> history = new ArrayList<>();
        boolean success = true;

        try (Connection jdbc = dynamicDataSourceService.borrow(connection)) {
            try (Statement check = jdbc.createStatement(); ResultSet role = check.executeQuery(
                    "select rolsuper or rolcreaterole or rolcreatedb or rolreplication or rolbypassrls from pg_roles where rolname=current_user")) {
                if (!role.next() || role.getBoolean(1)) throw new BadRequestException("The SQL console requires a restricted database account without administrative privileges.");
            }
            for (ParsedStatement statement : statements) {
                // The database enforces the READ classification, including called functions and CTEs.
                jdbc.setReadOnly(statement.kind() == StatementKind.READ || !connection.getAccessMode().allowsWrites());
                jdbc.setAutoCommit(false);
                StatementResultRes result = runOne(jdbc, statement, maxRows);
                if (result.getError() == null) jdbc.commit(); else jdbc.rollback();
                jdbc.setAutoCommit(true);
                results.add(result);
                history.add(toHistory(projectId, connection, result));
                if (result.getError() != null) {
                    // Everything after a failure is abandoned. Continuing would apply the rest of
                    // the script to a database that is no longer in the state it assumed.
                    success = false;
                    break;
                }
            }
        } catch (SQLException e) {
            // Failure to get a connection at all - the database is down, or the credentials have
            // been changed underneath us. Nothing ran, so there is nothing to report per statement.
            throw new BadRequestException("Could not open the connection: " + e.getMessage());
        }

        record(history);
        return QueryExecRes.builder()
                .confirmationRequired(false)
                .warnings(List.of())
                .results(results)
                .success(success)
                .elapsedMs(System.currentTimeMillis() - startedAt)
                .build();
    }

    private StatementResultRes runOne(Connection jdbc, ParsedStatement statement, int maxRows) {
        long startedAt = System.currentTimeMillis();
        try (Statement jdbcStatement = jdbc.createStatement()) {
            jdbcStatement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            // One row past the limit, so the difference between "exactly 200 rows" and "at least
            // 200 rows" is a fact rather than a guess.
            jdbcStatement.setMaxRows(maxRows + 1);

            boolean hasResultSet = jdbcStatement.execute(statement.sql());
            if (!hasResultSet) {
                return base(statement, startedAt)
                        .rowCount(jdbcStatement.getUpdateCount())
                        .columns(List.of())
                        .columnTypes(List.of())
                        .rows(List.of())
                        .build();
            }
            try (ResultSet rs = jdbcStatement.getResultSet()) {
                return readRows(statement, rs, maxRows, startedAt);
            }
        } catch (SQLException e) {
            // The database's own message is the useful one - it names the column, the constraint or
            // the syntax error, which no message written here could.
            return base(statement, startedAt).error(e.getMessage()).build();
        }
    }

    private StatementResultRes readRows(ParsedStatement statement, ResultSet rs,
                                        int maxRows, long startedAt) throws SQLException {
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();

        List<String> columns = new ArrayList<>(columnCount);
        List<String> columnTypes = new ArrayList<>(columnCount);
        for (int i = 1; i <= columnCount; i++) {
            columns.add(metaData.getColumnLabel(i));
            columnTypes.add(metaData.getColumnTypeName(i));
        }

        List<List<Object>> rows = new ArrayList<>();
        boolean truncated = false;
        while (rs.next()) {
            if (rows.size() == maxRows) {
                truncated = true;
                break;
            }
            List<Object> row = new ArrayList<>(columnCount);
            for (int i = 1; i <= columnCount; i++) {
                row.add(cell(rs, i));
            }
            rows.add(row);
        }

        return base(statement, startedAt)
                .columns(columns)
                .columnTypes(columnTypes)
                .rows(rows)
                .rowCount(rows.size())
                .truncated(truncated)
                .build();
    }

    /**
     * One cell, as something JSON can carry.
     *
     * <p>Numbers, booleans and strings go through untouched so the grid can right-align a number
     * and show a null as a null rather than as the word. Everything else - timestamps, arrays,
     * json, uuid, enums, the driver's own types - becomes its text form, which is what the database
     * would print anyway. Binary is the exception: a preview, because nobody wants a megabyte of
     * hex in a table cell.</p>
     */
    private Object cell(ResultSet rs, int columnIndex) throws SQLException {
        Object value = rs.getObject(columnIndex);
        return switch (value) {
            case null -> null;
            case Number number -> number;
            case Boolean bool -> bool;
            case String string -> string;
            case byte[] bytes -> "\\x" + HexFormat.of().formatHex(bytes, 0, Math.min(bytes.length, BINARY_PREVIEW_BYTES))
                    + (bytes.length > BINARY_PREVIEW_BYTES ? "..." : "");
            default -> value.toString();
        };
    }

    private StatementResultRes.StatementResultResBuilder base(ParsedStatement statement, long startedAt) {
        return StatementResultRes.builder()
                .index(statement.index())
                .sql(statement.sql())
                .kind(statement.kind())
                .columns(List.of())
                .columnTypes(List.of())
                .rows(List.of())
                .elapsedMs(System.currentTimeMillis() - startedAt);
    }

    private StatementWarningRes toWarning(ParsedStatement statement, boolean production) {
        return StatementWarningRes.builder()
                .index(statement.index())
                .kind(statement.kind())
                .preview(statement.preview())
                .message(warningMessage(statement, production))
                .build();
    }

    /**
     * The production prefix comes first and the shape of the statement second, because which
     * database this is aimed at is the more important of the two facts and the one a confirmation
     * dialog should lead with.
     */
    private String warningMessage(ParsedStatement statement, boolean production) {
        String prefix = production ? "This runs against a PRODUCTION database. " : "";
        if (!statement.unguarded()) {
            return prefix + "It changes data there.";
        }
        return prefix + switch (statement.kind()) {
            case UPDATE -> "This UPDATE has no WHERE clause. It will change every row in the table.";
            case DELETE -> "This DELETE has no WHERE clause. It will remove every row in the table.";
            case TRUNCATE -> "TRUNCATE empties the table completely, and is not undone by deleting nothing.";
            case DROP -> "DROP permanently removes the object and everything stored in it.";
            default -> "This statement could not be recognised, so what it will do cannot be checked first.";
        };
    }

    private QueryHistory toHistory(Long projectId, DbConnection connection, StatementResultRes result) {
        return QueryHistory.builder()
                .userId(authenticatedUser.getId())
                .projectId(projectId)
                .connectionId(connection.getId())
                .connectionName(connection.getName())
                .statementSql(truncate(result.getSql(), HISTORY_SQL_LIMIT))
                .kind(result.getKind())
                .succeeded(result.getError() == null)
                .rowCount(result.getRowCount())
                .elapsedMs(result.getElapsedMs())
                .errorMessage(truncate(result.getError(), HISTORY_ERROR_LIMIT))
                .build();
    }

    /**
     * History is written after the fact and never blocks the answer. The statements have already
     * run; failing to write the log afterwards must not turn a successful query into an error the
     * user cannot act on.
     */
    private void record(List<QueryHistory> history) {
        if (history.isEmpty()) {
            return;
        }
        try {
            queryHistoryRepository.saveAll(history);
        } catch (RuntimeException e) {
            log.warn("Could not record {} console history row(s).", history.size(), e);
        }
    }

    /** Absent means the default; anything else is clamped rather than rejected. */
    private int rowLimit(Integer requested) {
        return requested == null ? DEFAULT_MAX_ROWS : Math.clamp(requested, 1, MAX_ROWS_CEILING);
    }

    private String truncate(String value, int limit) {
        if (value == null) {
            return null;
        }
        return value.length() <= limit ? value : value.substring(0, limit);
    }
}
