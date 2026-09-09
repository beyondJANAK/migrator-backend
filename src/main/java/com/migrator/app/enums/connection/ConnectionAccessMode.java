package com.migrator.app.enums.connection;

import lombok.Getter;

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
