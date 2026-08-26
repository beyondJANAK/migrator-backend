package com.migrator.app.controller.console;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.console.QueryExecReq;
import com.migrator.app.dto.req.console.QueryHistoryFilterReq;
import com.migrator.app.dto.req.console.QueryTabReq;
import com.migrator.app.dto.req.console.TabOrderReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.console.QueryConsoleService;
import com.migrator.app.service.console.QueryTabService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The SQL console.
 *
 * <p>Every endpoint is gated on VIEW of {@code SQL_CONSOLE} in the project, which is only
 * permission to <em>open</em> a console. What may actually be run through it is decided per
 * statement inside {@link QueryConsoleService}, because a single request can carry a SELECT and a
 * DROP, and one annotation cannot tell them apart.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Console.CONSOLE_URL)
public class QueryConsoleController extends BaseController {

    private final QueryConsoleService queryConsoleService;
    private final QueryTabService queryTabService;

    /**
     * Runs a script - or refuses it, returning the warnings that have to be confirmed first. Both
     * are a 200: a refusal pending confirmation is an answer, not a failure.
     */
    @PostMapping(ApiConstants.Console.EXECUTE)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> execute(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryExecReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        queryConsoleService.execute(projectId, request.getData()),
                        Message.SUCCESS, "Query executed"));
    }

    @GetMapping(ApiConstants.Console.TABS)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listTabs(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.listTabs(projectId),
                        Message.SUCCESS, "Tabs fetched"));
    }

    /** Create or update one tab. Called on a debounce while the user types, so it stays cheap. */
    @PostMapping(ApiConstants.Console.TABS)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> saveTab(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryTabReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.saveTab(projectId, request.getData()),
                        Message.SAVE, "Tab"));
    }

    /** Applies a complete tab order. Sent whole, for the reason in {@code QueryTabService}. */
    @PostMapping(ApiConstants.Console.REORDER_TABS)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> reorderTabs(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<TabOrderReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.reorderTabs(projectId, request.getData()),
                        Message.UPDATE, "Tab order"));
    }

    @PostMapping(ApiConstants.Console.DELETE_TAB)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> deleteTab(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.deleteTab(projectId, id),
                        Message.DELETED, "Tab"));
    }

    /** The caller's own past statements. Private, so there is no permission that widens it. */
    @PostMapping(ApiConstants.Console.HISTORY)
    @RequiresPermission(module = ModuleCode.SQL_CONSOLE, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listHistory(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryHistoryFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        queryConsoleService.listHistory(projectId, request.getData()),
                        Message.SUCCESS, "History fetched"));
    }
}
