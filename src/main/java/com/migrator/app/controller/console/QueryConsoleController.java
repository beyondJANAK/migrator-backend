package com.migrator.app.controller.console;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.console.QueryExecReq;
import com.migrator.app.dto.req.console.QueryHistoryFilterReq;
import com.migrator.app.dto.req.console.QueryTabReq;
import com.migrator.app.service.console.QueryConsoleService;
import com.migrator.app.service.console.QueryTabService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
    @PreAuthorize("hasPermission(#projectId, 'SQL_CONSOLE', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> execute(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryExecReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        queryConsoleService.execute(projectId, request.getData(), urn),
                        Message.SUCCESS, "Query executed"));
    }

    @GetMapping(ApiConstants.Console.TABS)
    @PreAuthorize("hasPermission(#projectId, 'SQL_CONSOLE', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listTabs(@PathVariable Long projectId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.listTabs(projectId, urn),
                        Message.SUCCESS, "Tabs fetched"));
    }

    /** Create or update one tab. Called on a debounce while the user types, so it stays cheap. */
    @PostMapping(ApiConstants.Console.TABS)
    @PreAuthorize("hasPermission(#projectId, 'SQL_CONSOLE', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> saveTab(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryTabReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.saveTab(projectId, request.getData(), urn),
                        Message.SAVE, "Tab"));
    }

    @PostMapping(ApiConstants.Console.DELETE_TAB)
    @PreAuthorize("hasPermission(#projectId, 'SQL_CONSOLE', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> deleteTab(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        queryTabService.deleteTab(projectId, id, urn),
                        Message.DELETED, "Tab"));
    }

    /** The caller's own past statements. Private, so there is no permission that widens it. */
    @PostMapping(ApiConstants.Console.HISTORY)
    @PreAuthorize("hasPermission(#projectId, 'SQL_CONSOLE', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listHistory(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<QueryHistoryFilterReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        queryConsoleService.listHistory(projectId, request.getData(), urn),
                        Message.SUCCESS, "History fetched"));
    }
}
