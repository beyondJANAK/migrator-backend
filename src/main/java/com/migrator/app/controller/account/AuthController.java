package com.migrator.app.controller.account;

import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.constants.ApiConstants;
import com.migrator.app.dto.req.account.AuthReq;
import com.migrator.app.dto.req.account.RefreshTokenReq;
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
import org.springframework.http.HttpHeaders;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Auth.AUTH_URL)
public class AuthController extends BaseController {

    private final AuthService authService;

    @PostMapping(ApiConstants.Auth.LOGIN)
    public ResponseEntity<GlobalApiRes<AuthRes>> login(@Valid @RequestBody GlobalApiReq<AuthReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        authService.login(request.getData(), urn),
                        Message.SUCCESS, "Authenticated"));
    }

    /**
     * Ends the session by blacklisting the presented access token. Whitelisted like login, so a
     * token that is already expired can still be "logged out" without a 401.
     */
    @PostMapping(ApiConstants.Auth.LOGOUT)
    public ResponseEntity<GlobalApiRes<?>> logout(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        String token = authorizationHeader != null && authorizationHeader.startsWith("Bearer ")
                ? authorizationHeader.substring(7)
                : null;
        return ResponseEntity.ok(
                successResponse(
                        authService.logout(token, urn),
                        Message.SUCCESS, "Logged out"));
    }

    @PostMapping(ApiConstants.Auth.REFRESH_TOKEN)
    public ResponseEntity<GlobalApiRes<AuthRes>> refreshToken(@Valid @RequestBody GlobalApiReq<RefreshTokenReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        authService.refreshToken(request.getData(), urn),
                        Message.SUCCESS, "Token refreshed"));
    }
}
