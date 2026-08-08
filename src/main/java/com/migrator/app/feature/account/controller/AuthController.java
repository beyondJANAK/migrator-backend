package com.migrator.app.feature.account.controller;

import com.migrator.app.common.base.controller.BaseController;
import com.migrator.app.common.constants.GlobalAppConstants;
import com.migrator.app.common.dto.req.GlobalApiReq;
import com.migrator.app.common.dto.res.GlobalApiRes;
import com.migrator.app.common.enums.Message;
import com.migrator.app.feature.account.constants.ApiConstants;
import com.migrator.app.feature.account.dto.req.AuthReq;
import com.migrator.app.feature.account.dto.res.AuthRes;
import com.migrator.app.feature.account.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Auth.AUTH_URL)
public class AuthController extends BaseController {

    private final AuthService authService;

    @PostMapping(ApiConstants.Auth.LOGIN)
    public ResponseEntity<GlobalApiRes<AuthRes>> login(
            @Valid @RequestBody GlobalApiReq<AuthReq> request,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(authService.login(request.getData(), urn), Message.SUCCESS, "Authenticated"));
    }
}
