package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum SourceJoinType {

    /** Keep only rows that match on both sides. */
    INNER("Only rows present in both"),

    /** Keep every base row; joined columns come out null where there is no match. */
    LEFT("Every row, matched or not");

    private final String label;

    SourceJoinType(String label) {
        this.label = label;
    }

}
