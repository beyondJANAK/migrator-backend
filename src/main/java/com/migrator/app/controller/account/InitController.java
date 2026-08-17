package com.migrator.app.controller.account;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.service.account.InitService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The bootstrap endpoint the frontend calls to learn what the current user may see and do.
 *
 * <p>Ungated on purpose: any authenticated user may ask what their own permissions are, and the
 * answer is built from their own grants and memberships, so it can only ever describe them.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Init.INIT_URL)
public class InitController extends BaseController {

    private final InitService initService;

    /** Identity + screens + projects and environments. Called once after login. */
    @GetMapping
    public ResponseEntity<GlobalApiRes<?>> init(@RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        initService.getInit(urn),
                        Message.SUCCESS, "Init fetched"));
    }
}
