package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.*;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.profile.*;
import com.migrator.app.service.migration.source.SourceHandle;

import java.util.*;

/** Explicit limits shared by preflight and execution, until richer recovery keys are implemented. */
final class ExecutionCapabilities {
    private ExecutionCapabilities() { }
    static List<String> issues(SourceHandle source, DbConnection destination, TableMappingRes table,
            Map<String,List<SchemaColumnRes>> sourceSchema, Map<String,List<SchemaColumnRes>> destinationSchema,
            List<ColumnMappingRes> columns) {
        List<String> issues = new ArrayList<>();
        if (source.connection() != null && keys(sourceSchema.getOrDefault(table.getSourceTable(),List.of())).size() != 1)
            issues.add("Execution requires a single-column source primary key for durable paging and retry.");
        if (keys(destinationSchema.getOrDefault(table.getDestinationTable(),List.of())).size() != 1)
            issues.add("Execution requires a single-column destination primary key for recovery and rollback.");
        if (!ExecutionPlanService.schema(table.getDestinationSchema(),destination).equals(ExecutionPlanService.schema(null,destination)))
            issues.add("Use a connection whose default schema matches the destination mapping; cross-schema introspection is not supported.");
        if (source.connection() != null && !ExecutionPlanService.schema(table.getSourceSchema(),source.connection()).equals(ExecutionPlanService.schema(null,source.connection())))
            issues.add("Use a source connection whose default schema matches this mapping.");
        KeyStrategy strategy = table.getEffectiveKeyStrategy();
        if (strategy == KeyStrategy.FROM_SOURCE_COLUMN)
            issues.add("This key strategy is not implemented. Use destination-generated, derived, or explicitly mapped source keys.");
        if (strategy == KeyStrategy.DETERMINISTIC_UUID) {
            if (table.getLogicalEntity() == null || table.getSourceBusinessKey() == null)
                issues.add("A derived key is computed from the logical entity and business key; name both on this table.");
            // The derived value is a UUID and is written as one. A narrower or differently typed
            // key column would take it as text and the two databases would disagree about what the
            // key is - or the insert would simply be rejected.
            String keyType = destinationSchema.getOrDefault(table.getDestinationTable(), List.of())
                    .stream()
                    .filter(SchemaColumnRes::isPrimaryKey)
                    .map(SchemaColumnRes::getDataType)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .map(type -> type.toLowerCase(Locale.ROOT))
                    .orElse("");
            if (!keyType.isEmpty() && !keyType.contains("uuid"))
                issues.add("A derived key needs a uuid destination primary key; " + table.getDestinationTable() + " has " + keyType + ".");
        }
        if (table.getSourceJoins() != null) for (SourceJoinRes join : table.getSourceJoins()) {
            var keys = keys(sourceSchema.getOrDefault(join.getJoinTable(),List.of()));
            Set<String> targets = new HashSet<>();
            if (join.getJoinOn() != null) for (String pair : join.getJoinOn().split(",")) {
                String[] sides=pair.split("=");
                if (sides.length == 2) targets.add(sides[1].trim().replaceFirst("^.*\\.", "").toLowerCase(Locale.ROOT));
            }
            if (keys.isEmpty() || !targets.containsAll(keys)) issues.add("Join " + join.getAlias() + " must match every joined primary-key column. Expanding joins cannot be paged safely.");
            if (source.connection() != null && !ExecutionPlanService.schema(join.getJoinSchema(),source.connection()).equals(ExecutionPlanService.schema(null,source.connection()))) issues.add("Joined tables must use the source connection's default schema.");
        }
        for (ColumnMappingRes column : columns) if (column.isIncluded()) {
            if (column.getResolvePhase() == ResolvePhase.DEFERRED) issues.add("Deferred writes do not yet support durable recovery. Resolve the dependency before executing.");
            if (column.getLookup() != null) {
                var action = column.getLookup().getOnMissing();
                if (action == LookupMissingAction.CREATE_MISSING || action == LookupMissingAction.SKIP_ROW)
                    issues.add("Lookup action " + action + " is not implemented; choose fail, null or default.");
            }
        }
        return issues;
    }
    private static Set<String> keys(List<SchemaColumnRes> columns) {
        Set<String> keys=new HashSet<>();
        columns.stream().filter(SchemaColumnRes::isPrimaryKey).forEach(c -> keys.add(c.getColumnName().toLowerCase(Locale.ROOT)));
        return keys;
    }
}
