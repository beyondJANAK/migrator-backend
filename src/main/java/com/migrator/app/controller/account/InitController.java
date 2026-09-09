package com.migrator.app.controller.account;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.service.account.InitService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Init.INIT_URL)
public class InitController extends BaseController {

    private final InitService initService;

    /** Identity + screens + projects and environments. Called once after login. */
    @GetMapping
    public ResponseEntity<GlobalApiRes<?>> init() {
        return ResponseEntity.ok(
                successResponse(
                        initService.getInit(),
                        Message.SUCCESS, "Init fetched"));
    }
}
