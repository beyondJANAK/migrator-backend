package com.migrator.app.enums.connection;

import lombok.Getter;

/**
 * What this platform is permitted to do through a connection, independent of what its database
 * credentials would allow.
 *
 * <p>The credential is the real control and a genuinely read-only database role is still the right
 * answer for a production source. This flag is the control that exists <em>here</em>, for the very
 * common case where the only credential anyone has is one that can write: it is set once, on the
 * connection, by whoever configured it, and no permission grant anywhere overrides it. A caller
 * with DELETE on the SQL console still cannot run a DELETE through a {@code READ_ONLY} connection.</p>
 *
 * <p>It is deliberately a property of the connection rather than of the person: "this database is
 * not ours to change" is a fact about the database, and it should not have to be re-decided every
 * time someone new is given access to the project.</p>
 */
@Getter
public enum ConnectionAccessMode {

    /** Reads only. Every write, DDL and unclassified statement is refused before it is sent. */
    READ_ONLY("Read only"),

    /** Reads and writes, subject to the caller's permissions and to the connection's credential. */
    READ_WRITE("Read and write");

    private final String label;

    ConnectionAccessMode(String label) {
        this.label = label;
    }

    public boolean allowsWrites() {
        return this == READ_WRITE;
    }
}
