package com.migrator.app.service.migration;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Which PostgreSQL types this platform can actually read and write (platform review §28).
 *
 * <p>Separate from {@code TypeCompatibility}, which answers a different question. That one asks
 * whether a <i>pairing</i> is sensible - text into a date is worth a warning. This one asks whether
 * the platform can handle the type <b>at all</b>, on either side, whatever it is paired with. An
 * array column is not an incompatible pairing; it is a column the reader and writer have no
 * representation for, and the honest thing is to name it during preflight rather than fail on row
 * one of a run.</p>
 *
 * <p>Three levels rather than two, because "we cannot do this" and "this works if the data is what
 * you think it is" are genuinely different answers and collapsing them would either block work that
 * is fine or wave through work that is not.</p>
 */
@Component
public class PostgresTypeSupport {

    public enum Support {
        /** Read and written as an ordinary value. */
        FULL,
        /** Handled, but with a condition the profile cannot check for itself. */
        RISKY,
        /** No representation in the reader or the writer. Refused during preflight. */
        NONE
    }

    /**
     * {@code information_schema.columns.data_type} reports every array as this one word, whatever
     * it is an array of, so the element type is not even visible here.
     */
    private static final String ARRAY = "array";

    /** Enums, domains and composite types all arrive under this single name. */
    private static final String USER_DEFINED = "user-defined";

    private static final Set<String> RISKY_TYPES = Set.of(
            "json", "jsonb", "bytea", "xml", "money",
            "timestamp with time zone", "timestamptz", "time with time zone", "timetz");

    /** What the platform can do with this column's type. */
    public Support supportFor(String rawType) {
        String type = normalise(rawType);
        if (type.isEmpty()) {
            return Support.FULL;
        }
        if (type.equals(ARRAY) || type.endsWith("[]")) {
            return Support.NONE;
        }
        if (type.equals(USER_DEFINED) || RISKY_TYPES.contains(type)) {
            return Support.RISKY;
        }
        return Support.FULL;
    }

    /**
     * Why it is refused or flagged, in the words the report shows. Each one says what would go
     * wrong rather than restating the type name the reader can already see.
     */
    public String explain(String rawType) {
        String type = normalise(rawType);
        if (type.equals(ARRAY) || type.endsWith("[]")) {
            return "Array columns are not migrated. The reader has no way to represent one and the "
                    + "writer no way to put it back; skip the column, or replace it with a text "
                    + "column and a transformation.";
        }
        if (type.equals(USER_DEFINED)) {
            return "This is an enum, domain or composite type. It migrates as text and the "
                    + "destination has to accept the exact values the source holds - one value "
                    + "outside the destination's definition fails that row.";
        }
        return switch (type) {
            case "json", "jsonb" -> "Migrated as text. Every value has to be a valid document; one "
                    + "that is not fails the row rather than arriving malformed.";
            case "bytea" -> "Binary data is carried through as bytes. Large values are held in "
                    + "memory a batch at a time, so keep the batch size low on this table.";
            case "xml" -> "Migrated as text, and the destination parses it. A value the source "
                    + "tolerated and the destination does not will fail that row.";
            case "money" -> "The money type is formatted using the server's locale, so the same "
                    + "value can read differently on the two databases. A numeric column is safer.";
            case "timestamp with time zone", "timestamptz", "time with time zone", "timetz" ->
                    "Time-zone-aware values are converted using each server's setting. Where the "
                            + "two differ, the value moves. Check both before a large run.";
            default -> "This type needs care.";
        };
    }

    /** Strips the length or precision {@code information_schema} tacks on, and the case. */
    private String normalise(String rawType) {
        if (rawType == null) {
            return "";
        }
        String type = rawType.trim().toLowerCase(Locale.ROOT);
        int paren = type.indexOf('(');
        return paren > 0 ? type.substring(0, paren).trim() : type;
    }
}
