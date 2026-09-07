package com.migrator.app.service.migration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.res.rollback.RollbackIssueRes;
import com.migrator.app.dto.res.rollback.RollbackPreviewRes;
import com.migrator.app.dto.res.rollback.RollbackResultRes;
import com.migrator.app.dto.res.rollback.RollbackTableRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.RollbackBlocker;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.migration.MigrationIdMapRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.migration.MigrationRunTableRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Undoing a migration run (roadmap slice 16).
 *
 * <h3>What makes this possible at all</h3>
 * <p>Nothing new is recorded for rollback. Since slice 8 the engine has written a
 * {@code migration_id_map} row for every entity it inserted, carrying the destination table and the
 * key the destination assigned, and {@code TableOrderResolver} has computed the order tables must
 * be written in. Rollback is those two facts read backwards: walk the map, delete children before
 * parents.</p>
 *
 * <h3>Why most of this class is refusals</h3>
 * <p>This is the only irreversible operation in the platform, and the identity map is <b>not</b>
 * simply "rows this run created" - which is the assumption a naive rollback would make, and it
 * would destroy data. Three paths in {@code DestinationWriter} put a key in the map for a row the
 * run did not create:</p>
 *
 * <ul>
 *   <li>{@code UPDATE} with a key column records the key of a row that already existed - the write
 *       matched it, and {@code Written.inserted} is false but the key is real.</li>
 *   <li>{@code UPSERT} records a key whether it inserted or matched: {@code on conflict do update}
 *       returns a row either way, and the writer reports {@code inserted = true} for both.</li>
 *   <li>A mapping with no logical entity or no business key records <em>nothing</em>, so rows it
 *       wrote are invisible here and would silently survive a rollback that claimed to be complete.</li>
 * </ul>
 *
 * <p>So a run is only rolled back when every table it wrote was insert-only and tracked. Anything
 * else is refused, per table, by name. A partial rollback is worse than no rollback: it leaves the
 * destination in a state nobody asked for and nobody can describe.</p>
 *
 * <h3>Read from the run, not from the profile</h3>
 * <p>Eligibility and delete order come from the run's own {@code mapping_snapshot}, never from the
 * profile as it stands today. A profile edited since the run would otherwise describe tables this
 * run never touched, in an order it never used - and the rollback would be built on a description
 * of a different migration.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RollbackService {

    /**
     * Destination keys deleted per statement.
     *
     * <p>Large enough that a million-row rollback is a thousand statements rather than a million;
     * small enough that the {@code in (...)} list stays inside what PostgreSQL will plan sensibly
     * and the transaction holding it stays short.</p>
     */
    private static final int DELETE_BATCH = 1_000;

    /** Text key types need no cast; casting a string to itself is noise in every statement. */
    private static final Set<String> TEXT_TYPES = Set.of(
            "text", "character varying", "varchar", "character", "char", "bpchar", "name", "citext");

    private final MigrationRunRepository runRepository;
    private final MigrationRunTableRepository runTableRepository;
    private final MigrationIdMapRepository idMapRepository;
    private final DbConnectionRepository connectionRepository;
    private final DynamicDataSourceService dataSourceService;
    private final ProjectAccess projectAccess;
    private final ObjectMapper objectMapper;
    private final String className = this.getClass().getName();

    // --- preview ----------------------------------------------------------------------------------

    /**
     * What a rollback would remove, without removing anything.
     *
     * <p>Always safe to call, including on a run that cannot be rolled back — the issues are the
     * useful part of that answer. The screen is expected to show this before offering the button.</p>
     */
    public RollbackPreviewRes preview(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return buildPreview(requireRun(projectId, runId));
    }

    // --- the rollback ------------------------------------------------------------------------------

    /**
     * Deletes the rows this run inserted, children first.
     *
     * <p><b>One transaction per table, not one for the whole rollback.</b> A single transaction
     * would be the tidier promise, but a ten-million-row rollback held open across every table
     * bloats the destination and locks it for the duration — on a database somebody else is using.
     * Per-table is the honest trade, and it is safe in the direction that matters: tables are
     * cleared in reverse dependency order, so a failure part-way leaves parents whose children are
     * gone. That is a consistent destination. The reverse — orphaned children pointing at deleted
     * parents — is the state this ordering exists to prevent.</p>
     *
     * <p>Each table's identity-map rows are removed as that table commits, which makes the whole
     * operation resumable: run it again and it picks up at the table it stopped on, because the
     * tables already done no longer have anything to delete.</p>
     */
    @Transactional
    public RollbackResultRes rollback(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);

        MigrationRun run = requireRun(projectId, runId);
        RollbackPreviewRes preview = buildPreview(run);

        if (preview.isAlreadyRolledBack()) {
            throw new BadRequestException("This run was already rolled back on "
                    + run.getRolledBackAt() + ".");
        }
        if (!preview.isEligible()) {
            // Every reason, not the first: being told about one blocking mapping at a time is three
            // trips through a dialog that deletes data.
            throw new BadRequestException("This run cannot be rolled back. "
                    + preview.getIssues().stream().map(this::describe)
                    .reduce((a, b) -> a + " " + b).orElse(""));
        }

        DbConnection destination = requireDestination(run);
        JdbcTemplate jdbc = dataSourceService.jdbcTemplate(destination);
        String schema = destination.getSchemaName();
        List<Long> chain = preview.getRunChain();

        long deleted = 0;
        int cleared = 0;
        String stoppedAt = null;
        String error = null;

        for (RollbackTableRes table : preview.getTables()) {
            try {
                deleted += clearTable(jdbc, schema, table.getDestinationTable(), chain);
                table.setCleared(true);
                cleared++;
            } catch (RuntimeException e) {
                // Not rethrown. Everything already deleted is deleted, and the caller has to be told
                // exactly how far it got - an exception here would report a failure and leave them
                // guessing which half of the destination it applied to.
                stoppedAt = table.getDestinationTable();
                error = rootMessage(e);
                log.error("Rollback of run {} stopped at {}: {}", runId, stoppedAt, error, e);
                break;
            }
        }

        boolean complete = stoppedAt == null;
        if (complete) {
            run.setRolledBackAt(LocalDateTime.now());
            run.setRolledBackBy(projectAccess.userId());
            run.setRolledBackRows(deleted + zeroIfNull(run.getRolledBackRows()));
            runRepository.save(run);
        }

        return RollbackResultRes.builder()
                .runId(runId)
                .complete(complete)
                .deletedRows(deleted)
                .tablesCleared(cleared)
                .tables(preview.getTables())
                .stoppedAtTable(stoppedAt)
                .error(error)
                .build();
    }

    // --- one table ---------------------------------------------------------------------------------

    /**
     * Deletes one table's rows, in batches, then forgets them.
     *
     * <p>The key column is read from the destination's live schema rather than from the identity
     * map, which stores the key's <em>value</em> and type but not the column it came from. That is
     * the right source anyway: the delete has to name a column that exists now, not one that existed
     * when the run happened.</p>
     */
    private long clearTable(JdbcTemplate jdbc, String schema, String table, List<Long> chain) {
        String keyColumn = keyColumnOf(jdbc, schema, table);
        String keyType = idMapRepository.findKeyTypeByRunsAndTable(chain, table).orElse(null);
        String qualified = quote(schema) + "." + quote(table);

        long deleted = 0;
        while (true) {
            List<String> keys = idMapRepository.findKeysByRunsAndTable(chain, table, DELETE_BATCH);
            if (keys.isEmpty()) {
                break;
            }
            String placeholders = keys.stream()
                    .map(key -> placeholder(keyType))
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("");
            String sql = "delete from %s where %s in (%s)"
                    .formatted(qualified, quote(keyColumn), placeholders);

            // Destination first, then the map. They are different databases and cannot share a
            // transaction, so one of them has to be second - and this is the order that fails
            // safely: keys left in the map whose rows are already gone cost a second attempt one
            // delete of nothing, where the reverse would forget rows that still exist.
            deleted += jdbc.update(sql, keys.toArray());

            // By key, not by table. Clearing the whole table here would end this loop after one
            // batch and leave the rest of the destination rows in place, under a rollback that
            // reported success.
            idMapRepository.deleteByRunsAndTableAndKeys(chain, table, keys);
        }
        // Anything left is a key whose row the destination no longer had - already deleted by hand,
        // or by an interrupted earlier attempt. The rows are gone either way; the map should say so.
        idMapRepository.deleteByRunsAndTable(chain, table);
        return deleted;
    }

    /**
     * The destination table's single-column primary key.
     *
     * <p>Refuses rather than guessing when there is not exactly one. A composite key cannot be
     * matched by the single value the identity map holds, and a table with no key at all gives the
     * delete no {@code where} clause — which would empty the table. That case should already have
     * been caught by {@link RollbackBlocker#NO_RECORDED_KEYS} during the preview; this is the second
     * line, on the statement that would do the damage.</p>
     */
    private String keyColumnOf(JdbcTemplate jdbc, String schema, String table) {
        List<String> keys = jdbc.queryForList("""
                select a.attname
                from pg_index i
                join pg_attribute a on a.attrelid = i.indrelid and a.attnum = any(i.indkey)
                where i.indrelid = cast(? as regclass) and i.indisprimary
                """, String.class, quote(schema) + "." + quote(table));

        if (keys.size() != 1) {
            throw new BadRequestException("\"" + table + "\" has "
                    + (keys.isEmpty() ? "no primary key" : keys.size() + " primary key columns")
                    + ", so the rows this run wrote cannot be identified for deletion.");
        }
        return keys.getFirst();
    }

    // --- preview construction ----------------------------------------------------------------------

    private RollbackPreviewRes buildPreview(MigrationRun run) {
        List<Long> chain = runChain(run);
        List<RollbackIssueRes> issues = new ArrayList<>();

        RollbackPreviewRes.RollbackPreviewResBuilder preview = RollbackPreviewRes.builder()
                .runId(run.getId())
                .profileName(run.getProfileName())
                .destinationConnectionName(run.getDestinationConnectionName())
                .destinationEnvironmentName(run.getDestinationEnvironmentName())
                .destinationProduction(run.isDestinationProduction())
                .runChain(chain)
                .alreadyRolledBack(run.getRolledBackAt() != null);

        if (run.getRolledBackAt() != null) {
            issues.add(issue(RollbackBlocker.ALREADY_ROLLED_BACK, null));
        }
        if (!run.getStatus().isTerminal()) {
            issues.add(issue(RollbackBlocker.RUN_NOT_FINISHED, null));
        }

        Snapshot snapshot = readSnapshot(run);
        if (snapshot == null) {
            issues.add(issue(RollbackBlocker.NO_SNAPSHOT, null));
            return preview.eligible(false).issues(issues).tables(List.of()).totalRows(0).build();
        }

        // Rows this run says it wrote, per destination table - the evidence half of the check below.
        Map<String, Long> written = writtenRowsByTable(chain);

        List<RollbackTableRes> tables = new ArrayList<>();
        long total = 0;
        boolean anyMapRows = false;

        // Reverse write order. Children before parents, or the first foreign key still pointing at a
        // parent refuses the delete.
        List<SnapshotTable> reversed = new ArrayList<>(snapshot.tables());
        java.util.Collections.reverse(reversed);

        int order = 0;
        for (SnapshotTable table : reversed) {
            long rows = idMapRepository.countByRunsAndTable(chain, table.destinationTable());
            anyMapRows |= rows > 0;

            if (table.writeMode() != null && table.writeMode().requiresKeyColumns()) {
                issues.add(issue(RollbackBlocker.WRITE_MODE_MAY_HAVE_MATCHED,
                        table.destinationTable()));
            } else if (rows == 0 && zeroIfNull(written.get(table.destinationTable())) > 0) {
                // Purely evidence-based: it says it wrote rows, and the map holds none of their
                // keys. That covers a destination table with no single-column primary key (nothing
                // to capture from a `returning` clause) and a run made before rollback existed,
                // without this having to know which - both need the same answer, and asking the
                // catalogue would be a second round trip to a worse one.
                //
                // Note this deliberately no longer asks whether the mapping declares a logical
                // entity. It used to, and that made every ordinary table-to-table profile
                // permanently un-rollbackable; the engine now records insert-only writes either way.
                issues.add(issue(RollbackBlocker.NO_RECORDED_KEYS, table.destinationTable()));
            }

            if (rows > 0) {
                tables.add(RollbackTableRes.builder()
                        .destinationTable(table.destinationTable())
                        .rows(rows)
                        .deleteOrder(order++)
                        .cleared(false)
                        .build());
                total += rows;
            }
        }

        // Nothing recorded anywhere, for a run that says it wrote rows. Either the identity map was
        // released to reclaim the space, or the run predates rollback support. Indistinguishable
        // from here and identical in consequence, so it is one message that names both.
        if (!anyMapRows && run.getSuccessRows() > 0 && run.getRolledBackAt() == null) {
            issues.add(issue(RollbackBlocker.NOTHING_RECORDED, null));
        }

        return preview
                .eligible(issues.isEmpty() && total > 0)
                .issues(issues)
                .tables(tables)
                .totalRows(total)
                .build();
    }

    /**
     * Every run whose rows belong to this one.
     *
     * <p>Follows {@code resumedFromRunId} back to the first attempt. A paused and resumed migration
     * writes under a new run id each time it starts, so "undo this run" means undoing the chain -
     * rolling back only the last attempt would leave everything the earlier ones committed, which
     * is the worst possible outcome for an operation whose whole promise is completeness.</p>
     *
     * <p>Bounded by a visited set: a cycle in the chain would be corrupt data rather than anything
     * the engine can produce, but an unbounded walk over it would hang the request rather than
     * report it.</p>
     */
    private List<Long> runChain(MigrationRun run) {
        List<Long> chain = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        MigrationRun current = run;
        while (current != null && seen.add(current.getId())) {
            chain.add(current.getId());
            Long previous = current.getResumedFromRunId();
            current = previous == null ? null : runRepository.findById(previous).orElse(null);
        }
        return chain;
    }

    /** Rows each destination table reports having written, across the chain. */
    private Map<String, Long> writtenRowsByTable(List<Long> chain) {
        Map<String, Long> written = new LinkedHashMap<>();
        for (Long id : chain) {
            runTableRepository.findByRun(id).forEach(table ->
                    written.merge(table.getDestinationTable(), table.getSuccessRows(), Long::sum));
        }
        return written;
    }

    // --- the run's own snapshot ---------------------------------------------------------------------

    private record SnapshotTable(String destinationTable, WriteMode writeMode) {
    }

    private record Snapshot(List<SnapshotTable> tables) {
    }

    /**
     * What the run recorded about itself when it started.
     *
     * <p>The source of truth for a rollback, in preference to the profile, which may have been
     * edited since - repointed at another connection, had tables added or removed, had a write mode
     * changed. Any of those would make the current profile a description of a different migration
     * than the one being undone.</p>
     *
     * <p>Returns null rather than throwing on unreadable JSON. A snapshot that will not parse is a
     * reason to refuse the rollback, which the caller states properly; an exception here would be a
     * stack trace where an explanation belongs.</p>
     */
    private Snapshot readSnapshot(MigrationRun run) {
        if (run.getMappingSnapshot() == null || run.getMappingSnapshot().isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(run.getMappingSnapshot());
            JsonNode tables = root.path("tables");
            if (!tables.isArray() || tables.isEmpty()) {
                return null;
            }
            List<SnapshotTable> parsed = new ArrayList<>();
            for (JsonNode table : tables) {
                parsed.add(new SnapshotTable(
                        text(table, "destinationTable"),
                        writeMode(text(table, "writeMode"))));
            }
            return new Snapshot(parsed);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Run {} has an unreadable mapping snapshot: {}", run.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * A write mode name from the snapshot.
     *
     * <p>An unrecognised value resolves to {@code UPSERT}, the most restrictive mode, so a snapshot
     * written by a future version naming a mode this one has never heard of <b>blocks</b> the
     * rollback rather than being waved through as insert-only.</p>
     */
    private WriteMode writeMode(String value) {
        if (value == null) {
            return WriteMode.UPSERT;
        }
        try {
            return WriteMode.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return WriteMode.UPSERT;
        }
    }

    // --- helpers ------------------------------------------------------------------------------------

    private MigrationRun requireRun(Long projectId, Long runId) {
        MigrationRun run = runRepository.findById(runId)
                .filter(candidate -> candidate.getProjectId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No migration run with id " + runId + " in this project."));
        return run;
    }

    private DbConnection requireDestination(MigrationRun run) {
        if (run.getDestinationConnectionId() == null) {
            throw new BadRequestException(
                    "This run recorded no destination connection, so there is nowhere to delete from.");
        }
        return connectionRepository.findById(run.getDestinationConnectionId())
                .orElseThrow(() -> new BadRequestException(
                        "The destination connection this run wrote to (\""
                                + run.getDestinationConnectionName()
                                + "\") no longer exists, so its rows cannot be removed."));
    }

    private RollbackIssueRes issue(RollbackBlocker blocker, String table) {
        return RollbackIssueRes.builder()
                .code(blocker.name())
                .destinationTable(table)
                .message(blocker.getMessage())
                .build();
    }

    private String describe(RollbackIssueRes issue) {
        return issue.getDestinationTable() == null
                ? issue.getMessage()
                : "\"" + issue.getDestinationTable() + "\": " + issue.getMessage();
    }

    /** {@code ?} or {@code cast(? as uuid)} — the identity map stores every key as text. */
    private String placeholder(String keyType) {
        if (keyType == null || TEXT_TYPES.contains(keyType.toLowerCase(Locale.ROOT))) {
            return "?";
        }
        return "cast(? as " + keyType + ")";
    }

    /** Double-quoted, with embedded quotes doubled — the identifier reaches SQL as itself. */
    private String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.toString() : current.getMessage();
    }

    /**
     * One string field off a snapshot node, or null.
     *
     * <p>Null for absent <em>and</em> for JSON null, which Jackson distinguishes and nothing here
     * needs to: a snapshot written before a field existed and one that recorded it as null both mean
     * "this table declared none", which is what the eligibility check asks.</p>
     */
    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private long zeroIfNull(Long value) {
        return value == null ? 0 : value;
    }
}
