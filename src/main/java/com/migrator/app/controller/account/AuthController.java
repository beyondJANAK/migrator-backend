package com.migrator.app.controller.account;

import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.constants.ApiConstants;
import com.migrator.app.dto.req.account.AuthReq;
import com.migrator.app.dto.res.account.AuthRes;
import com.migrator.app.service.account.AuthService;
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
