package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadRequestException extends AppException {

    public BadRequestException(String source, Message message, Object... args) {
        super(message, HttpStatus.BAD_REQUEST, source, args);
    }

    public BadRequestException(Message message, Object... args) {
        super(message, HttpStatus.BAD_REQUEST, args);
    }

    public BadRequestException(String rawMessage, String source) {
        super(rawMessage, HttpStatus.BAD_REQUEST, source);
    }

    public BadRequestException(String rawMessage) {
        super(rawMessage, HttpStatus.BAD_REQUEST);
    }

    public BadRequestException(Object... args) {
        super(Message.INVALID, HttpStatus.BAD_REQUEST, args);
    }

    public BadRequestException() {
        super(Message.INVALID, HttpStatus.BAD_REQUEST, "request");
    }
}
