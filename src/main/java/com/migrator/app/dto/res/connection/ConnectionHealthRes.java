package com.migrator.app.dto.res.connection;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter
@Setter
public class ConnectionHealthRes {
    private long checks;
    private long failures;
    private Double availabilityPercent;
    private Double averageLatencyMs;
    private LocalDateTime lastCheckedAt;
}
