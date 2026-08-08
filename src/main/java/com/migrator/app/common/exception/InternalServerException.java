package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class InternalServerException extends AppException {
    public InternalServerException(String source, Message message, Object... args) {
        super(message, HttpStatus.INTERNAL_SERVER_ERROR, source, args);
    }

    public InternalServerException(Message message, Object... args) {
        super(message, HttpStatus.INTERNAL_SERVER_ERROR, args);
    }

    public InternalServerException(String rawMessage, String source) {
        super(rawMessage, HttpStatus.INTERNAL_SERVER_ERROR, source);
    }

    public InternalServerException(String rawMessage) {
        super(rawMessage, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    public InternalServerException() {
        super(Message.INTERNAL_SERVER_ERROR, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
