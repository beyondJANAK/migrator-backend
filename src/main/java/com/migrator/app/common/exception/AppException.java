package com.migrator.app.common.exception;

import com.migrator.app.common.enums.Message;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;

import java.io.Serial;

@Getter
@NoArgsConstructor
public class AppException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private Message messageCode;
    private String message;
    private Object[] args;
    private int status;
    private String source;

    public AppException(Message messageCode, HttpStatus status, String source, Object... args) {
        super(messageCode.getCode());
        this.messageCode = messageCode;
        this.args = args;
        this.status = status.value();
        this.source = source;
    }

    public AppException(Message messageCode, HttpStatus status, Object... args) {
        super(messageCode.getCode());
        this.messageCode = messageCode;
        this.args = args;
        this.status = status.value();
    }

    public AppException(String message, HttpStatus status, String source) {
        super(message);
        this.message = message;
        this.status = status.value();
        this.source = source;
    }

    public AppException(String message, HttpStatus status) {
        super(message);
        this.message = message;
        this.status = status.value();
    }
}
