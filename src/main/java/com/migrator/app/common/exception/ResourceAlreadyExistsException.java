package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class ResourceAlreadyExistsException extends AppException {

    public ResourceAlreadyExistsException(String source, Message message, Object... args) {
        super(message, HttpStatus.CONFLICT, source, args);
    }

    public ResourceAlreadyExistsException(Message message, Object... args) {
        super(message, HttpStatus.CONFLICT, args);
    }

    public ResourceAlreadyExistsException(String rawMessage, String source) {
        super(rawMessage, HttpStatus.CONFLICT, source);
    }

    public ResourceAlreadyExistsException(String rawMessage) {
        super(rawMessage, HttpStatus.CONFLICT);
    }

    public ResourceAlreadyExistsException(Object... args) {
        super(Message.RESOURCE_ALREADY_EXISTS, HttpStatus.CONFLICT, args);
    }

    public ResourceAlreadyExistsException() {
        super(Message.RESOURCE_ALREADY_EXISTS, HttpStatus.CONFLICT, "Data");
    }
}
