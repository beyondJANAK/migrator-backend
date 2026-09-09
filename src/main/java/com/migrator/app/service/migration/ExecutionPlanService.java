package com.migrator.app.service.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.excel.ExcelSheetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/** Versioned execution contract. Drift is rejected instead of silently mixing two plans. */
@Service
@RequiredArgsConstructor
public class ExecutionPlanService {
    private final ObjectMapper json;
    private final EnvironmentRepository environments;
    private final ExcelSheetRepository sheets;
    public String capture(PreflightService.Resolved resolved) {
        if (!resolved.canProceed()) throw new BadRequestException("Fix the preflight blockers before starting.");
        try {
            ObjectNode plan = json.createObjectNode();
            plan.put("formatVersion", 2);
            plan.put("profileVersion", resolved.profile().getVersion());
            plan.put("batchSize", resolved.profile().getBatchSize());
            plan.set("keyStrategy", json.valueToTree(resolved.profile().getKeyStrategy()));
            plan.set("source", resolved.source().connection() != null
                    ? connectionIdentity(resolved.source().connection())
                    : json.valueToTree(Map.of("excelId", resolved.source().excel().getId(),
                            "objectKey", resolved.source().excel().getObjectKey())));
            if (resolved.source().excel() != null) {
                plan.set("excelSheets", json.valueToTree(sheets.findBySource(resolved.source().excel().getId()).stream()
                    .map(sheet -> Map.of("name",sheet.getSheetName(), "index",sheet.getSheetIndex(), "headerRow",sheet.getHeaderRow(), "columns",sheet.getColumnsJson())).toList()));
            }
            plan.set("destination", connectionIdentity(resolved.destination()));
            plan.set("sourceColumns", json.valueToTree(resolved.sourceColumns()));
            plan.set("destinationColumns", json.valueToTree(resolved.destinationColumns()));
            var tables = plan.putArray("tables");
            var ordered = new ArrayList<>(resolved.includedTables());
            ordered.sort(Comparator.comparingInt(t -> resolved.tableOrder().indexOf(t.getDestinationTable().toLowerCase(Locale.ROOT))));
            for (var mapping : ordered) {
                ObjectNode table = json.valueToTree(mapping);
                table.put("tableMappingId", mapping.getId());
                table.put("destinationSchema", schema(mapping.getDestinationSchema(), resolved.destination()));
                table.set("columns", json.valueToTree(resolved.columnsByTable().getOrDefault(mapping.getId(), List.of())));
                tables.add(table);
            }
            return json.writeValueAsString(plan);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot record the execution plan", e);
        }
    }

    public void assertMatches(MigrationRun run, PreflightService.Resolved resolved) {
        JsonNode saved = read(run);
        try {
            if (!saved.equals(json.readTree(capture(resolved)))) {
                throw new BadRequestException("This run's configuration or connection changed. Restore the original configuration or start a new run.");
            }
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    public JsonNode read(MigrationRun run) {
        try {
            JsonNode plan = json.readTree(run.getMappingSnapshot() == null ? "{}" : run.getMappingSnapshot());
            if (plan.path("formatVersion").asInt() != 2 || run.getExecutionId() == null) {
                throw new BadRequestException("This legacy run has no verified recovery plan. Start a new run after reconciling its destination.");
            }
            return plan;
        } catch (JsonProcessingException e) {
            throw new BadRequestException("The saved execution plan is unreadable.");
        }
    }

    public void assertDestination(MigrationRun run, DbConnection destination) {
        JsonNode recorded = read(run).path("destination");
        JsonNode current = connectionIdentity(destination);
        // Production is an environment policy and may be reclassified after a run. The physical
        // target identity is what protects rollback; policy changes are handled by the confirmation
        // and authorization checks, not by pretending it is another database.
        for (String field : List.of("id", "projectId", "environmentId", "host", "port", "database", "schema")) {
            if (!Objects.equals(recorded.path(field).asText(null), current.path(field).asText(null))) {
                throw new BadRequestException("The recorded destination differs for '" + field
                        + "' (saved=" + recorded.path(field).asText("<missing>")
                        + ", current=" + current.path(field).asText("<missing>") + ").");
            }
        }
    }

    private JsonNode connectionIdentity(DbConnection c) {
        ObjectNode identity = json.createObjectNode();
        identity.put("id", c.getId()); identity.put("projectId", c.getProjectId());
        identity.put("environmentId", c.getEnvironmentId()); identity.put("host", c.getHost());
        identity.put("port", c.getPort()); identity.put("database", c.getDatabaseName());
        identity.put("schema", schema(null, c));
        var environment=environments.findById(c.getEnvironmentId()).orElseThrow(() -> new BadRequestException("The connection environment is missing."));
        identity.put("production",environment.isProduction());
        return identity;
    }
    public static String schema(String override, DbConnection connection) {
        if (override != null && !override.isBlank()) return override;
        return connection.getSchemaName() == null || connection.getSchemaName().isBlank() ? "public" : connection.getSchemaName();
    }
}
