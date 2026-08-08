package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.UNAUTHORIZED)
public class UnauthorizedException extends AppException {

    public UnauthorizedException(String source, Message message, Object... args) {
        super(message, HttpStatus.UNAUTHORIZED, source, args);
    }

    public UnauthorizedException(Message message, Object... args) {
        super(message, HttpStatus.UNAUTHORIZED, args);
    }

    public UnauthorizedException(String rawMessage, String source) {
        super(rawMessage, HttpStatus.UNAUTHORIZED, source);
    }

    public UnauthorizedException(String rawMessage) {
        super(rawMessage, HttpStatus.UNAUTHORIZED);
    }

    public UnauthorizedException() {
        super(Message.UNAUTHORIZED, HttpStatus.UNAUTHORIZED, "request");
    }
}
