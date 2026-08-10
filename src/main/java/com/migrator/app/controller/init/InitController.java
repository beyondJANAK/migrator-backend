package com.migrator.app.controller.init;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.service.init.InitService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bootstrap endpoints the frontend calls to learn what the current user may see and do.
 *
 * <p>No {@code @RequiresPermission} here on purpose: any authenticated user may ask what their own
 * permissions are. The project call authorizes itself by checking the caller holds a role in that
 * project.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Init.INIT_URL)
public class InitController extends BaseController {

    private final InitService initService;

    /** Identity + system screens + accessible projects. Called once after login. */
    @GetMapping
    public ResponseEntity<GlobalApiRes<?>> init(
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(initService.getInit(urn), Message.SUCCESS, "Init fetched"));
    }

    /** Screens + permissions for one project. Called when the user opens that project. */
    @GetMapping(ApiConstants.Init.PROJECT)
    public ResponseEntity<GlobalApiRes<?>> projectInit(
            @PathVariable Long projectId,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(initService.getProjectInit(projectId, urn), Message.SUCCESS, "Project init fetched"));
    }
}
