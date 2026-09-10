package com.migrator.app.dto.res.connection;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter
@Setter
public class ConnectionCheckRes {
    private Long id;
    private LocalDateTime checkedAt;
    private boolean reachable;
    private long elapsedMs;
    private String triggerKind;
    private String message;
    private String checkedByName;
}
