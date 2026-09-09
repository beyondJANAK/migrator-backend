package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum ResolvePhase {

    /** Written with the row. Everything is this unless it cannot be. */
    IMMEDIATE("With the row"),

    /** Left null on insert and filled by a second pass, for a reference the ordering cannot satisfy. */
    DEFERRED("After every row exists");

    private final String label;

    ResolvePhase(String label) {
        this.label = label;
    }

}
