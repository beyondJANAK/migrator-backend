package com.migrator.app.service.migration;

import com.fasterxml.jackson.databind.JsonNode;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.res.rollback.RollbackIssueRes;
import com.migrator.app.dto.res.rollback.RollbackPreviewRes;
import com.migrator.app.dto.res.rollback.RollbackResultRes;
import com.migrator.app.dto.res.rollback.RollbackTableRes;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Rollback uses the destination journal, including writes committed before an app checkpoint. */
@Service
@RequiredArgsConstructor
public class RollbackService {

    private final NullAwareBeanUtils nullAwareBeanUtils;
    private final MigrationRunRepository runs;
    private final RunAccess access;
    private final ProjectAccess projects;
    private final ExecutionPlanService plans;
    private final DynamicDataSourceService sources;

    public RollbackPreviewRes preview(Long projectId, Long runId) {
        MigrationRun run = access.require(projectId,runId);
        return preview(run, ledger(run));
    }
    private DestinationLedger ledger(MigrationRun run) {
        var destination = access.writableDestination(run);
        plans.assertDestination(run,destination);
        return new DestinationLedger(sources.jdbcTemplate(destination));
    }
    private List<JsonNode> reverseTables(MigrationRun run) {
        List<JsonNode> tables=new ArrayList<>();
        plans.read(run).path("tables").forEach(tables::add);
        Collections.reverse(tables);
        return tables;
    }
    private RollbackPreviewRes preview(MigrationRun run, DestinationLedger ledger) {
        List<RollbackIssueRes> issues=new ArrayList<>();
        if (!run.getStatus().isTerminal()) issues.add(issue("RUN_NOT_FINISHED", "Stop the run before rollback."));
        if (run.getRolledBackAt()!=null) issues.add(issue("ALREADY_ROLLED_BACK", "This run was already rolled back."));
        List<RollbackTableRes> tables=new ArrayList<>();
        long total=0;
        for (var table: reverseTables(run)) {
            String mode=table.path("writeMode").asText();
            if (!Set.of("INSERT","INSERT_WITH_IDS").contains(mode)) issues.add(issue("WRITE_MODE_MAY_HAVE_MATCHED", "Rollback only supports insert-only runs."));
            long count=ledger.count(run.getExecutionId(),table.path("tableMappingId").asLong());
            tables.add(new RollbackTableRes(label(table), count, tables.size(), count==0));
            total+=count;
        }
        RollbackPreviewRes mappedRollbackPreviewRes = nullAwareBeanUtils.copy(run, RollbackPreviewRes::new);
        mappedRollbackPreviewRes.setRunId(run.getId());
        mappedRollbackPreviewRes.setRunChain(List.of(run.getId()));
        mappedRollbackPreviewRes.setAlreadyRolledBack(run.getRolledBackAt()!=null);
        mappedRollbackPreviewRes.setIssues(issues);
        mappedRollbackPreviewRes.setTables(tables);
        mappedRollbackPreviewRes.setTotalRows(total);
        mappedRollbackPreviewRes.setEligible(issues.isEmpty() && (total>0 || ledger.rollbackStarted(run.getExecutionId())));
        return mappedRollbackPreviewRes;
    }
    @Transactional
    public RollbackResultRes rollback(Long projectId, Long runId, String confirmation) {
        if (!("ROLLBACK " + runId).equals(confirmation)) throw new BadRequestException("Type ROLLBACK " + runId + " to confirm deletion.");
        MigrationRun run=access.require(projectId,runId);
        access.lock(run);
        DestinationLedger ledger=ledger(run);
        RollbackPreviewRes preview=preview(run,ledger);
        if (!preview.isEligible()) throw new BadRequestException("This run is not eligible for rollback.");
        ledger.beginRollback(run.getExecutionId()); // Durable even if the application transaction fails.
        long deleted=0; int cleared=0; String stopped=null; String error=null;
        List<JsonNode> tables=reverseTables(run);
        for (int i=0;i<tables.size();i++) {
            var table=tables.get(i);
            try {
                deleted+=ledger.rollback(run.getExecutionId(),table.path("tableMappingId").asLong());
                preview.getTables().get(i).setCleared(true); cleared++;
            } catch (RuntimeException e) { stopped=label(table); error=e.getMessage(); break; }
        }
        if (stopped==null) {
            run.setRolledBackAt(LocalDateTime.now()); run.setRolledBackBy(projects.userId());
            run.setRolledBackRows(ledger.totalDeleted(run.getExecutionId())); runs.save(run);
        }
        return new RollbackResultRes(runId, stopped==null, deleted, cleared, preview.getTables(), stopped, error);
    }
    private static String label(JsonNode table) { return table.path("destinationSchema").asText()+"."+table.path("destinationTable").asText(); }
    private static RollbackIssueRes issue(String code,String message) { return RollbackIssueRes.builder().code(code).message(message).build(); }
}
