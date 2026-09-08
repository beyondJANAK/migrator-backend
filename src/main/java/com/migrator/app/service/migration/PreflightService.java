package com.migrator.app.service.migration;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.migration.PreflightCheckRes;
import com.migrator.app.dto.res.migration.PreflightRes;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.enums.profile.SourceKind;
import com.migrator.app.repo.excel.ExcelSourceRepository;
import com.migrator.app.service.migration.source.SourceHandle;
import com.migrator.app.service.migration.source.SourceReaders;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.enums.migration.IssueSeverity;
import com.migrator.app.enums.migration.PreflightCheck;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.service.connection.DynamicDataSourceService;
import com.migrator.app.service.profile.MappingService;
import com.migrator.app.service.profile.ProfileService;
import com.migrator.app.service.profile.TypeCompatibility;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Can this profile run right now (platform review §20)?
 *
 * <p>Its own step, not the dry run's first phase. The failures it catches - a destination column
 * renamed after the profile was written, a connection that has since been disabled, foreign keys
 * that form a cycle - are not data problems, and finding them should not cost a pass over the
 * source. Slice 8 runs exactly this before every real execution too, which is the point: the check
 * that protects a production run must not be one somebody has to remember to press.</p>
 *
 * <p>Everything here is read-only and everything is reported rather than thrown. A preflight that
 * stopped at the first problem would have to be run once per problem, and the profile that has one
 * missing column usually has three.</p>
 */
@Service
@RequiredArgsConstructor
public class PreflightService {

    private final ProfileService profileService;
    private final ProjectAccess projectAccess;
    private final MappingService mappingService;
    private final DbConnectionRepository connectionRepository;
    private final EnvironmentRepository environmentRepository;
    private final DynamicDataSourceService dataSourceService;
    private final TableOrderResolver tableOrderResolver;
    private final PostgresTypeSupport typeSupport;
    private final SourceReaders readers;
    private final ExcelSourceRepository excelSourceRepository;
    private final TypeCompatibility typeCompatibility;
    private final String className = this.getClass().getName();

    /**
     * The whole profile resolved once, so preflight and the dry run that follows it read the same
     * picture and neither pays for the other's queries a second time.
     */
    public record Resolved(MigrationProfile profile,
                           SourceHandle source,
                           DbConnection destination,
                           List<TableMappingRes> includedTables,
                           Map<Long, List<ColumnMappingRes>> columnsByTable,
                           Map<String, List<SchemaColumnRes>> sourceColumns,
                           Map<String, List<SchemaColumnRes>> destinationColumns,
                           List<String> tableOrder,
                           PreflightRes preflight) {

        public boolean canProceed() {
            return preflight.isPassed();
        }
    }

    public PreflightRes check(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return resolve(projectId, profileId).preflight();
    }

    /**
     * Runs every check and returns the schema it read while doing so.
     *
     * <p>Introspection is the expensive part - two round trips per table pairing - and the dry run
     * needs exactly the same facts to compose its rows. Handing them back rather than letting it
     * ask again is the difference between one pass over the catalogues and two.</p>
     */
    public Resolved resolve(Long projectId, Long profileId) {
        projectAccess.assertCanAccess(projectId);
        return resolve(projectId, profileId, true);
    }

    /**
     * The same checks, run by the engine on a background thread.
     *
     * <p>{@code asCaller = false} skips only the caller-reachability check on the two connections.
     * That question was answered when the run was started, on a request thread; there is no current
     * user here to ask it of, and the request-scoped bean that would answer it throws rather than
     * denying when touched off a request.</p>
     */
    public Resolved resolveForEngine(Long projectId, Long profileId) {
        // No project-access assertion here, and that is the whole point of this method existing.
        // It runs on the migration executor, where there is no request and no current user —
        // ProjectAccess reads the request-scoped AuthenticatedUser, so asking here would throw
        // rather than deny, and every run would die on startup. Access was settled when the run was
        // started, on a request thread, by MigrationRunService.startRun.
        return resolve(projectId, profileId, false);
    }

    private Resolved resolve(Long projectId, Long profileId, boolean asCaller) {
        long startedAt = System.currentTimeMillis();
        MigrationProfile profile = asCaller
                ? profileService.requireProfile(projectId, profileId)
                : profileService.loadProfile(projectId, profileId);
        List<PreflightCheckRes> checks = new ArrayList<>();

        DbConnection destination = EntityLookupUtil.findByIdOrNull(
                connectionRepository, profile.getDestinationConnectionId());

        // The one place a source kind is turned into something readable. Everything below this line
        // - and everything in the engine - holds a SourceHandle and cannot ask what is inside it,
        // which is the platform review's §8 rule made structural rather than a convention.
        SourceHandle source = openSource(profile, checks);
        boolean connectionsUsable = checkConnections(source, destination, checks);
        List<TableMappingRes> included = profileService.listTableMappings(profile).stream()
                .filter(TableMappingRes::isIncluded)
                .toList();

        if (included.isEmpty()) {
            add(checks, PreflightCheck.NOTHING_MAPPED, IssueSeverity.BLOCKER, null,
                    "No table mapping is included in the run, so this profile would migrate nothing.");
        }

        Map<Long, List<ColumnMappingRes>> columnsByTable =
                mappingService.columnsByTableMapping(profile.getId());
        Map<String, List<SchemaColumnRes>> sourceColumns = new HashMap<>();
        Map<String, List<SchemaColumnRes>> destinationColumns = new HashMap<>();
        List<String> order = List.of();

        // Nothing below can be checked against a database that cannot be opened, and attempting it
        // would bury one connection failure under a hundred "table missing" findings.
        if (connectionsUsable && !included.isEmpty()) {
            Set<String> sourceTables = tableNames(source, checks);
            Set<String> destinationTables = destinationTables(destination, checks);

            for (TableMappingRes table : included) {
                checkTable(table, source, destination, sourceTables, destinationTables,
                        columnsByTable.getOrDefault(table.getId(), List.of()),
                        sourceColumns, destinationColumns, checks);
            }
            for (TableMappingRes table : included) {
                for (String problem : ExecutionCapabilities.issues(source, destination, table,
                        sourceColumns, destinationColumns, columnsByTable.getOrDefault(table.getId(), List.of()))) {
                    add(checks, PreflightCheck.EXECUTION_UNSUPPORTED, IssueSeverity.BLOCKER, table, problem);
                }
            }
            checkIdentity(included, columnsByTable, checks);
            order = checkOrder(included, columnsByTable, destination, destinationColumns, checks);
        }

        return new Resolved(profile, source, destination, included, columnsByTable,
                sourceColumns, destinationColumns, order,
                report(checks, order, System.currentTimeMillis() - startedAt));
    }

    // --- connections ---------------------------------------------------------------------------

    /** True when both databases can actually be opened; false stops the schema checks below. */
    private boolean checkConnections(SourceHandle source, DbConnection destination,
                                     List<PreflightCheckRes> checks) {
        boolean usable = true;
        if (source == null) {
            // openSource has already said what is wrong and why - repeating it here would give the
            // user the same problem twice under two different check names.
            usable = false;
        }
        if (destination == null) {
            add(checks, PreflightCheck.CONNECTION_MISSING, IssueSeverity.BLOCKER, null,
                    "The destination connection has been deleted.");
            usable = false;
        }
        if (!usable) {
            return false;
        }

        usable = sourceReachable(source, checks) & reachable(destination, "destination", checks);

        // A dry run only reads, so neither of these stops one - but both stop the real run this
        // check exists to protect, and learning that after a ten-minute dry run helps nobody.
        if (!destination.getAccessMode().allowsWrites()) {
            add(checks, PreflightCheck.DESTINATION_READ_ONLY, IssueSeverity.BLOCKER, null,
                    "The destination connection is read-only, so a real run could not write to it. "
                            + "A dry run is unaffected.");
        }
        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, destination.getEnvironmentId());
        if (environment != null && environment.isProduction()) {
            add(checks, PreflightCheck.DESTINATION_PRODUCTION, IssueSeverity.WARNING, null,
                    "The destination is in " + environment.getName()
                            + ", which is marked production. A real run there needs confirmation.");
        }
        return usable;
    }

    /**
     * The profile's source, as something a reader can be pointed at.
     *
     * <p>Returns null rather than throwing when the source is gone, so preflight reports it as a
     * blocking check alongside everything else it found instead of failing the whole request. A
     * profile whose connection was deleted has usually got other problems too, and seeing them
     * together is the point of preflight.</p>
     */
    private SourceHandle openSource(MigrationProfile profile, List<PreflightCheckRes> checks) {
        if (profile.getSourceKind() == SourceKind.EXCEL) {
            ExcelSource workbook = EntityLookupUtil.findByIdOrNull(
                    excelSourceRepository, profile.getExcelSourceId());
            if (workbook == null) {
                add(checks, PreflightCheck.CONNECTION_MISSING, IssueSeverity.BLOCKER, null,
                        "The uploaded workbook this profile reads from has been deleted. "
                                + "Upload it again, or repoint the profile.");
                return null;
            }
            if (workbook.getParseError() != null) {
                add(checks, PreflightCheck.CONNECTION_UNREACHABLE, IssueSeverity.BLOCKER, null,
                        workbook.getFileName() + " could not be read: " + workbook.getParseError());
                return null;
            }
            return SourceHandle.ofExcel(workbook);
        }

        DbConnection connection = EntityLookupUtil.findByIdOrNull(
                connectionRepository, profile.getSourceConnectionId());
        if (connection == null) {
            add(checks, PreflightCheck.CONNECTION_MISSING, IssueSeverity.BLOCKER, null,
                    "The source connection has been deleted. Repoint the profile before running it.");
            return null;
        }
        return SourceHandle.ofDatabase(connection);
    }

    /**
     * Whether the source can actually be read.
     *
     * <p>For a database that is a live {@code select 1}. For a workbook there is nothing to dial:
     * the file was parsed at upload and {@link #openSource} already refused it if that failed, so
     * reaching here means it is readable.</p>
     */
    private boolean sourceReachable(SourceHandle source, List<PreflightCheckRes> checks) {
        return !source.kind().isDatabase()
                || reachable(source.requireConnection(), "source", checks);
    }

    private boolean reachable(DbConnection connection, String side, List<PreflightCheckRes> checks) {
        if (!connection.isEnabled()) {
            add(checks, PreflightCheck.CONNECTION_DISABLED, IssueSeverity.BLOCKER, null,
                    "The " + side + " connection " + connection.getName() + " is disabled.");
            return false;
        }
        try {
            dataSourceService.jdbcTemplate(connection).queryForObject("select 1", Integer.class);
            return true;
        } catch (RuntimeException e) {
            add(checks, PreflightCheck.CONNECTION_UNREACHABLE, IssueSeverity.BLOCKER, null,
                    "The " + side + " database " + connection.getName() + " could not be reached: "
                            + rootMessage(e));
            return false;
        }
    }

    /**
     * The destination's tables.
     *
     * <p>Kept apart from the source's datasets, and deliberately typed to a connection. The
     * destination is always a database - there is no migrating <em>into</em> a spreadsheet - and
     * routing it through {@code SourceHandle} for the sake of symmetry would claim a generality that
     * does not exist and cannot be tested.</p>
     */
    private Set<String> destinationTables(DbConnection connection, List<PreflightCheckRes> checks) {
        try {
            Set<String> names = new LinkedHashSet<>();
            dataSourceService.listTables(connection)
                    .forEach(table -> names.add(table.getTableName().toLowerCase(Locale.ROOT)));
            return names;
        } catch (RuntimeException e) {
            add(checks, PreflightCheck.CONNECTION_UNREACHABLE, IssueSeverity.BLOCKER, null,
                    "The tables in " + connection.getName() + " could not be listed: "
                            + rootMessage(e));
            return Set.of();
        }
    }

    /** The datasets the source offers - table names, or sheet names. Same question either way. */
    private Set<String> tableNames(SourceHandle source, List<PreflightCheckRes> checks) {
        try {
            Set<String> names = new LinkedHashSet<>();
            readers.forSource(source).listDatasets(source)
                    .forEach(name -> names.add(name.toLowerCase(Locale.ROOT)));
            return names;
        } catch (RuntimeException e) {
            add(checks, PreflightCheck.CONNECTION_UNREACHABLE, IssueSeverity.BLOCKER, null,
                    "The tables in " + source.describe() + " could not be listed: "
                            + rootMessage(e));
            return Set.of();
        }
    }

    // --- one table pairing ---------------------------------------------------------------------

    private void checkTable(TableMappingRes table, SourceHandle source, DbConnection destination,
                            Set<String> sourceTables, Set<String> destinationTables,
                            List<ColumnMappingRes> columns,
                            Map<String, List<SchemaColumnRes>> sourceColumns,
                            Map<String, List<SchemaColumnRes>> destinationColumns,
                            List<PreflightCheckRes> checks) {
        boolean sourceExists = sourceTables.contains(table.getSourceTable().toLowerCase(Locale.ROOT));
        boolean destinationExists =
                destinationTables.contains(table.getDestinationTable().toLowerCase(Locale.ROOT));

        if (!sourceExists) {
            add(checks, PreflightCheck.SOURCE_TABLE_MISSING, IssueSeverity.BLOCKER, table,
                    table.getSourceTable() + " is not in the source database any more.");
        }
        if (!destinationExists) {
            add(checks, PreflightCheck.DESTINATION_TABLE_MISSING, IssueSeverity.BLOCKER, table,
                    table.getDestinationTable() + " is not in the destination database.");
        }
        if (!sourceExists || !destinationExists) {
            return;
        }

        List<SchemaColumnRes> sourceSchema = columnsOf(source, table.getSourceTable(), sourceColumns);
        List<SchemaColumnRes> destinationSchema =
                destinationColumnsOf(destination, table.getDestinationTable(), destinationColumns);

        // A joined source widens the set of column names the mappings may legitimately refer to,
        // so it has to be resolved before any of them is called missing.
        Set<String> availableSourceColumns = new LinkedHashSet<>();
        sourceSchema.forEach(column ->
                availableSourceColumns.add(column.getColumnName().toLowerCase(Locale.ROOT)));
        checkJoins(table, source, sourceTables, availableSourceColumns, sourceColumns, checks);

        Map<String, SchemaColumnRes> destinationByName = new HashMap<>();
        destinationSchema.forEach(column ->
                destinationByName.put(column.getColumnName().toLowerCase(Locale.ROOT), column));

        List<ColumnMappingRes> includedColumns = columns.stream()
                .filter(ColumnMappingRes::isIncluded)
                .toList();
        if (includedColumns.isEmpty()) {
            add(checks, PreflightCheck.NO_COLUMNS_MAPPED, IssueSeverity.BLOCKER, table,
                    table.getSourceTable() + " is included in the run but fills no columns, so it "
                            + "would migrate nothing.");
            return;
        }

        for (ColumnMappingRes column : includedColumns) {
            checkColumn(table, column, availableSourceColumns, destinationByName, checks);
        }
        checkRequiredColumnsFilled(table, includedColumns, destinationSchema, checks);
        checkKeyColumns(table, destinationByName, checks);
        checkBusinessKey(table, availableSourceColumns, checks);
        checkResumable(source, table, sourceSchema, checks);
    }

    private void checkColumn(TableMappingRes table, ColumnMappingRes column,
                             Set<String> sourceColumnNames,
                             Map<String, SchemaColumnRes> destinationByName,
                             List<PreflightCheckRes> checks) {
        SchemaColumnRes destination =
                destinationByName.get(column.getDestinationColumn().toLowerCase(Locale.ROOT));
        if (destination == null) {
            add(checks, PreflightCheck.DESTINATION_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                    column.getDestinationColumn() + " is not in " + table.getDestinationTable()
                            + " any more. It was probably renamed or dropped.",
                    column.getDestinationColumn());
            return;
        }
        if (destination.isGenerated()) {
            add(checks, PreflightCheck.GENERATED_COLUMN_MAPPED, IssueSeverity.BLOCKER, table,
                    column.getDestinationColumn() + " is computed by the destination, so writing to "
                            + "it fails on every row. Skip the column and let the database fill it.",
                    column.getDestinationColumn());
        }

        for (String sourceColumn : sourceColumnsOf(column)) {
            if (!sourceColumnNames.contains(bareName(sourceColumn))) {
                add(checks, PreflightCheck.SOURCE_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                        sourceColumn + " is not in " + table.getSourceTable()
                                + ", so " + column.getDestinationColumn() + " cannot be filled.",
                        column.getDestinationColumn());
            }
        }

        checkTypes(table, column, destination, checks);

        // §4 - a deferred column is written by a second pass, which is only possible where the
        // destination will hold a null in the meantime. The profile refuses this on save; the
        // schema can change afterwards, which is exactly what preflight is for.
        if (column.getResolvePhase() == ResolvePhase.DEFERRED && !destination.isNullable()) {
            add(checks, PreflightCheck.DESTINATION_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                    column.getDestinationColumn() + " is filled by a second pass but no longer "
                            + "accepts a null, so the first pass would fail on every row.",
                    column.getDestinationColumn());
        }
    }

    private void checkTypes(TableMappingRes table, ColumnMappingRes column,
                            SchemaColumnRes destination, List<PreflightCheckRes> checks) {
        PostgresTypeSupport.Support destinationSupport =
                typeSupport.supportFor(destination.getDataType());
        if (destinationSupport == PostgresTypeSupport.Support.NONE) {
            add(checks, PreflightCheck.UNSUPPORTED_TYPE, IssueSeverity.BLOCKER, table,
                    column.getDestinationColumn() + " is " + destination.getDataType() + ". "
                            + typeSupport.explain(destination.getDataType()),
                    column.getDestinationColumn());
            return;
        }
        if (destinationSupport == PostgresTypeSupport.Support.RISKY) {
            add(checks, PreflightCheck.RISKY_TYPE, IssueSeverity.WARNING, table,
                    column.getDestinationColumn() + " is " + destination.getDataType() + ". "
                            + typeSupport.explain(destination.getDataType()),
                    column.getDestinationColumn());
        }

        String sourceType = column.getSourceDataType();
        if (sourceType == null || column.getMappingType() != ColumnMappingType.DIRECT) {
            // Only a straight copy has two types to compare. Anything transformed or computed is
            // answered properly by the dry run, against real values.
            return;
        }
        if (typeSupport.supportFor(sourceType) == PostgresTypeSupport.Support.NONE) {
            add(checks, PreflightCheck.UNSUPPORTED_TYPE, IssueSeverity.BLOCKER, table,
                    "The source column for " + column.getDestinationColumn() + " is " + sourceType
                            + ". " + typeSupport.explain(sourceType),
                    column.getDestinationColumn());
            return;
        }
        if (!typeCompatibility.isCompatible(sourceType, destination.getDataType())) {
            add(checks, PreflightCheck.TYPE_MISMATCH, IssueSeverity.WARNING, table,
                    column.getDestinationColumn() + " copies " + sourceType + " into "
                            + destination.getDataType() + " with no transformation. The dry run "
                            + "will say whether the values actually convert.",
                    column.getDestinationColumn());
        }
    }

    /**
     * A destination column that will not take a null and that nothing fills.
     *
     * <p>The most common way a mapping that looks finished fails on row one, and it is invisible in
     * the editor: the column simply is not in the list of things anybody mapped. Primary keys and
     * columns with a default are excluded, since the database fills those itself.</p>
     */
    private void checkRequiredColumnsFilled(TableMappingRes table, List<ColumnMappingRes> included,
                                            List<SchemaColumnRes> destinationSchema,
                                            List<PreflightCheckRes> checks) {
        Set<String> filled = new LinkedHashSet<>();
        included.forEach(column ->
                filled.add(column.getDestinationColumn().toLowerCase(Locale.ROOT)));

        for (SchemaColumnRes column : destinationSchema) {
            if (column.isNullable() || column.isPrimaryKey() || column.isGenerated()) {
                continue;
            }
            if (!filled.contains(column.getColumnName().toLowerCase(Locale.ROOT))) {
                add(checks, PreflightCheck.REQUIRED_COLUMN_UNMAPPED, IssueSeverity.WARNING, table,
                        column.getColumnName() + " in " + table.getDestinationTable()
                                + " will not accept a null and nothing fills it. Every row fails "
                                + "unless the column has a database default.",
                        column.getColumnName());
            }
        }
    }

    /**
     * Whether a run could stop and continue part-way through this table.
     *
     * <p>The engine reads by keyset, which needs one column to walk and compare on. A table with a
     * composite primary key or none at all is read in a single unpaginated pass instead: correct,
     * and not resumable - pausing mid-table means re-reading it from the start on resume. Worth
     * knowing before a run of several hours rather than after one.</p>
     *
     * <p>A warning and never a blocker. Plenty of real tables have no surrogate key, and refusing to
     * migrate them would be a far bigger problem than the one being reported.</p>
     */
    private void checkResumable(SourceHandle source, TableMappingRes table,
                                List<SchemaColumnRes> sourceSchema,
                                List<PreflightCheckRes> checks) {
        if (sourceSchema.isEmpty()
                || readers.forSource(source).keyColumnFor(source, table, sourceSchema) != null) {
            return;
        }
        add(checks, PreflightCheck.NOT_RESUMABLE, IssueSeverity.WARNING, table,
                table.getSourceTable() + " has no single-column primary key, so it is read in one "
                        + "pass. A run paused during this table restarts it from the beginning - "
                        + "already-written rows are skipped, so nothing is duplicated, but the read "
                        + "is repeated.");
    }

    private void checkKeyColumns(TableMappingRes table, Map<String, SchemaColumnRes> destinationByName,
                                 List<PreflightCheckRes> checks) {
        for (String keyColumn : splitCsv(table.getKeyColumns())) {
            if (!destinationByName.containsKey(keyColumn.toLowerCase(Locale.ROOT))) {
                add(checks, PreflightCheck.KEY_COLUMNS_MISSING, IssueSeverity.BLOCKER, table,
                        "The key column " + keyColumn + " is not in " + table.getDestinationTable()
                                + ", so there is no way to tell which row to write.", keyColumn);
            }
        }
    }

    private void checkBusinessKey(TableMappingRes table, Set<String> sourceColumnNames,
                                  List<PreflightCheckRes> checks) {
        for (String keyColumn : splitCsv(table.getSourceBusinessKey())) {
            if (!sourceColumnNames.contains(bareName(keyColumn))) {
                add(checks, PreflightCheck.BUSINESS_KEY_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                        "The business key names " + keyColumn + ", which is not in "
                                + table.getSourceTable() + ". Nothing could resolve a reference to "
                                + table.getLogicalEntity() + ".", keyColumn);
            }
        }
    }

    private void checkJoins(TableMappingRes table, SourceHandle source, Set<String> sourceTables,
                            Set<String> availableColumns,
                            Map<String, List<SchemaColumnRes>> sourceColumns,
                            List<PreflightCheckRes> checks) {
        for (SourceJoinRes join : table.getSourceJoins() == null
                ? List.<SourceJoinRes>of() : table.getSourceJoins()) {
            if (!sourceTables.contains(join.getJoinTable().toLowerCase(Locale.ROOT))) {
                add(checks, PreflightCheck.JOINED_TABLE_MISSING, IssueSeverity.BLOCKER, table,
                        join.getJoinTable() + " is joined into " + table.getSourceTable()
                                + " but is not in the source database.");
                continue;
            }
            List<SchemaColumnRes> joined = columnsOf(source, join.getJoinTable(), sourceColumns);
            Set<String> joinedNames = new LinkedHashSet<>();
            joined.forEach(column -> joinedNames.add(column.getColumnName().toLowerCase(Locale.ROOT)));
            // Its columns become addressable as alias.column, which is what the column mappings
            // refer to and therefore what the missing-column check has to know about.
            joinedNames.forEach(name -> availableColumns.add(name.toLowerCase(Locale.ROOT)));

            for (String pair : splitCsv(join.getJoinOn())) {
                String[] sides = pair.split("=");
                if (sides.length != 2) {
                    continue;
                }
                if (!availableColumns.contains(bareName(sides[0].strip()))) {
                    add(checks, PreflightCheck.JOIN_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                            "The join to " + join.getJoinTable() + " matches on "
                                    + sides[0].strip() + ", which is not in "
                                    + table.getSourceTable() + ".");
                }
                if (!joinedNames.contains(bareName(sides[1].strip()))) {
                    add(checks, PreflightCheck.JOIN_COLUMN_MISSING, IssueSeverity.BLOCKER, table,
                            "The join to " + join.getJoinTable() + " matches on "
                                    + sides[1].strip() + ", which is not in "
                                    + join.getJoinTable() + ".");
                }
            }
        }
    }

    // --- identity and lookups --------------------------------------------------------------------

    /**
     * Whether every reference has something to resolve against (docs/RELATIONSHIPS.md §2, §3).
     *
     * <p>Two different failures, and the second is the subtle one. A lookup naming an entity no
     * included mapping produces resolves for nobody. A lookup naming one that is produced <i>after
     * this table runs</i> resolves for nobody either - and that one is invisible in the editor,
     * because the configuration is perfectly correct and only the order is wrong.</p>
     */
    private void checkIdentity(List<TableMappingRes> included,
                               Map<Long, List<ColumnMappingRes>> columnsByTable,
                               List<PreflightCheckRes> checks) {
        Map<String, Integer> producedAt = new HashMap<>();
        for (int position = 0; position < included.size(); position++) {
            TableMappingRes table = included.get(position);
            if (table.getLogicalEntity() != null) {
                producedAt.putIfAbsent(table.getLogicalEntity().strip().toLowerCase(Locale.ROOT),
                        position);
            }
        }

        for (int position = 0; position < included.size(); position++) {
            TableMappingRes table = included.get(position);
            for (ColumnMappingRes column : columnsByTable.getOrDefault(table.getId(), List.of())) {
                if (!column.isIncluded() || column.getLookup() == null
                        || column.getLookup().getResolveVia() != ResolveVia.IDENTITY_MAP) {
                    continue;
                }
                String entity = column.getLookup().getSourceEntity();
                Integer writtenAt = entity == null
                        ? null : producedAt.get(entity.strip().toLowerCase(Locale.ROOT));
                if (writtenAt == null) {
                    add(checks, PreflightCheck.ENTITY_NOT_PRODUCED, IssueSeverity.BLOCKER, table,
                            column.getDestinationColumn() + " resolves to "
                                    + (entity == null ? "an unnamed entity" : entity)
                                    + ", which no included table mapping produces.",
                            column.getDestinationColumn());
                } else if (writtenAt > position && column.getResolvePhase() != ResolvePhase.DEFERRED) {
                    add(checks, PreflightCheck.ENTITY_ORDER, IssueSeverity.BLOCKER, table,
                            column.getDestinationColumn() + " resolves to " + entity
                                    + ", which is written by " + included.get(writtenAt).getSourceTable()
                                    + " - after this table. Move that mapping earlier, or fill this "
                                    + "column in a second pass.",
                            column.getDestinationColumn());
                }
            }
        }
    }

    // --- ordering --------------------------------------------------------------------------------

    /**
     * The order the destination's foreign keys demand, and the cycles that make one impossible.
     *
     * <p>Deferred columns are removed from the graph first. That is not an optimisation - it is
     * what deferring <i>is</i>: a column filled by a second pass imposes no ordering constraint,
     * which is precisely how a cycle becomes writable.</p>
     */
    private List<String> checkOrder(List<TableMappingRes> included,
                                    Map<Long, List<ColumnMappingRes>> columnsByTable,
                                    DbConnection destination,
                                    Map<String, List<SchemaColumnRes>> destinationColumns,
                                    List<PreflightCheckRes> checks) {
        Map<String, Set<String>> dependencies = new HashMap<>();
        List<String> preferred = new ArrayList<>();
        Map<String, TableMappingRes> byDestination = new HashMap<>();

        for (TableMappingRes table : included) {
            String name = table.getDestinationTable().toLowerCase(Locale.ROOT);
            preferred.add(name);
            byDestination.putIfAbsent(name, table);
            dependencies.computeIfAbsent(name, key -> new LinkedHashSet<>());
        }

        for (TableMappingRes table : included) {
            String name = table.getDestinationTable().toLowerCase(Locale.ROOT);
            Set<String> deferredColumns = new LinkedHashSet<>();
            columnsByTable.getOrDefault(table.getId(), List.of()).stream()
                    .filter(column -> column.getResolvePhase() == ResolvePhase.DEFERRED)
                    .forEach(column ->
                            deferredColumns.add(column.getDestinationColumn().toLowerCase(Locale.ROOT)));

            for (SchemaColumnRes column : destinationColumns.getOrDefault(
                    table.getDestinationTable(), List.of())) {
                if (column.getReferencesColumn() == null
                        || deferredColumns.contains(column.getColumnName().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String parent = parentTableOf(column.getReferencesColumn());
                if (parent == null || parent.equals(name)) {
                    // A self-reference constrains nothing between tables; it is a cycle of one and
                    // the resolver reports it as such only when the column is not deferred.
                    if (parent != null) {
                        dependencies.get(name).add(parent);
                    }
                    continue;
                }
                if (dependencies.containsKey(parent)) {
                    dependencies.get(name).add(parent);
                } else {
                    add(checks, PreflightCheck.UNWRITTEN_PARENT, IssueSeverity.WARNING,
                            byDestination.get(name),
                            table.getDestinationTable() + "." + column.getColumnName()
                                    + " references " + parent + ", which this profile does not "
                                    + "write. Those rows have to already be there.",
                            column.getColumnName());
                }
            }
        }

        TableOrderResolver.Ordering ordering = tableOrderResolver.resolve(dependencies, preferred);
        for (List<String> cycle : ordering.cycles()) {
            add(checks, PreflightCheck.FOREIGN_KEY_CYCLE, IssueSeverity.BLOCKER,
                    byDestination.get(cycle.get(0)),
                    (cycle.size() == 1
                            ? cycle.get(0) + " references itself"
                            : String.join(" → ", cycle) + " → " + cycle.get(0))
                            + ", so there is no order that writes parents first. Set one of the "
                            + "columns in the loop to be filled after every row exists.");
        }
        return ordering.order();
    }

    // --- assembling the report ---------------------------------------------------------------------

    private PreflightRes report(List<PreflightCheckRes> checks, List<String> order, long elapsedMs) {
        // Blockers first: the list is read top-down and the things that stop a run belong there.
        List<PreflightCheckRes> sorted = checks.stream()
                .sorted(Comparator.comparing((PreflightCheckRes check) ->
                        check.getSeverity() == IssueSeverity.BLOCKER ? 0 : 1))
                .toList();
        long blockers = sorted.stream().filter(check -> check.getSeverity().isBlocker()).count();

        return PreflightRes.builder()
                .passed(blockers == 0)
                .blockerCount(blockers)
                .warningCount(sorted.size() - blockers)
                .elapsedMs(elapsedMs)
                .checks(sorted)
                .tableOrder(order)
                .build();
    }

    private void add(List<PreflightCheckRes> checks, PreflightCheck check, IssueSeverity severity,
                     TableMappingRes table, String detail) {
        add(checks, check, severity, table, detail, null);
    }

    private void add(List<PreflightCheckRes> checks, PreflightCheck check, IssueSeverity severity,
                     TableMappingRes table, String detail, String columnName) {
        checks.add(PreflightCheckRes.builder()
                .check(check)
                .title(check.getTitle())
                .category(check.getCategory())
                .severity(severity)
                .detail(detail)
                .tableMappingId(table == null ? null : table.getId())
                .sourceTable(table == null ? null : table.getSourceTable())
                .destinationTable(table == null ? null : table.getDestinationTable())
                .columnName(columnName)
                .build());
    }

    // --- helpers -----------------------------------------------------------------------------------

    /** Introspects a table once per preflight, however many mappings mention it. */
    /** Introspects a destination table once per preflight, however many mappings target it. */
    private List<SchemaColumnRes> destinationColumnsOf(DbConnection connection, String table,
                                                       Map<String, List<SchemaColumnRes>> cache) {
        return cache.computeIfAbsent(table, name -> {
            try {
                return dataSourceService.listColumns(connection, name);
            } catch (RuntimeException e) {
                return List.of();
            }
        });
    }

    private List<SchemaColumnRes> columnsOf(SourceHandle source, String dataset,
                                            Map<String, List<SchemaColumnRes>> cache) {
        return cache.computeIfAbsent(dataset, name -> {
            try {
                return readers.forSource(source).describe(source, name);
            } catch (RuntimeException e) {
                return List.of();
            }
        });
    }

    /** Every source column one mapping reads, whatever its type says that means. */
    private List<String> sourceColumnsOf(ColumnMappingRes column) {
        return switch (column.getMappingType()) {
            case DIRECT, SPLIT, LOOKUP -> column.getSourceColumn() == null
                    ? List.of() : List.of(column.getSourceColumn());
            case MERGE -> splitCsv(column.getSourceColumns());
            // A constant reads nothing, and an expression names its columns inside a string this
            // check has no business parsing - the dry run answers that one against real rows.
            case CONSTANT, EXPRESSION -> List.of();
        };
    }

    /** {@code schema.table.column} - the middle part is the table being referenced. */
    private String parentTableOf(String reference) {
        String[] parts = reference.split("\\.");
        return parts.length >= 2 ? parts[parts.length - 2].toLowerCase(Locale.ROOT) : null;
    }

    /** Drops an {@code alias.} prefix; the schema knows columns by their bare names. */
    private String bareName(String column) {
        int dot = column.indexOf('.');
        return (dot > 0 ? column.substring(dot + 1) : column).strip().toLowerCase(Locale.ROOT);
    }

    private List<String> splitCsv(String value) {
        if (value == null) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? error.toString() : cause.getMessage();
    }
}
