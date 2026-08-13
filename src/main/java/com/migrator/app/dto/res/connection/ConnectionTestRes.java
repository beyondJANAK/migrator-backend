package com.migrator.app.dto.res.connection;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The outcome of a connection test. A failure is a <b>successful</b> API response carrying
 * {@code reachable=false} rather than an error status: "the credentials are wrong" is an answer to
 * the question that was asked, and the screen needs to show the driver's own message to be useful.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ConnectionTestRes {

    private boolean reachable;

    /** Server version string when reachable, otherwise the driver's failure message. */
    private String message;

    /** Round-trip time in milliseconds, for spotting a link that works but is unusably slow. */
    private long elapsedMs;
}
