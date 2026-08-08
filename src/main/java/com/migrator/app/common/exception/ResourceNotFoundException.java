package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class ResourceNotFoundException extends AppException {

    public ResourceNotFoundException(String source, Message message, Object... args) {
        super(message, HttpStatus.NOT_FOUND, source, args);
    }

    public ResourceNotFoundException(Message message, Object... args) {
        super(message, HttpStatus.NOT_FOUND, args);
    }

    public ResourceNotFoundException(String rawMessage, String source) {
        super(rawMessage, HttpStatus.NOT_FOUND, source);
    }

    public ResourceNotFoundException(String rawMessage) {
        super(rawMessage, HttpStatus.NOT_FOUND);
    }

    public ResourceNotFoundException(Object... args) {
        super(Message.NOT_FOUND, HttpStatus.NOT_FOUND, args);
    }

    public ResourceNotFoundException() {
        super(Message.NOT_FOUND, HttpStatus.NOT_FOUND, "Data");
    }
}
