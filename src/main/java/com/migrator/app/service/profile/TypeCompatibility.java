package com.migrator.app.service.profile;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class TypeCompatibility {

    /** Coarse buckets - finer distinctions would imply a precision this check does not have. */
    private enum Family {
        TEXT, INTEGER, DECIMAL, BOOLEAN, DATE, TIME, TIMESTAMP, UUID, JSON, BINARY, OTHER
    }

    /** True when the pairing needs no warning. Unknown types pass - silence beats a false alarm. */
    public boolean isCompatible(String sourceType, String destinationType) {
        Family source = familyOf(sourceType);
        Family destination = familyOf(destinationType);

        if (source == Family.OTHER || destination == Family.OTHER) {
            return true;
        }
        if (source == destination) {
            return true;
        }
        // Everything has a text rendering, so a text destination accepts anything.
        if (destination == Family.TEXT) {
            return true;
        }
        // Widening a whole number into a decimal loses nothing.
        if (source == Family.INTEGER && destination == Family.DECIMAL) {
            return true;
        }
        // A date is a timestamp at midnight; the reverse truncates and is worth a warning.
        if (source == Family.DATE && destination == Family.TIMESTAMP) {
            return true;
        }
        // Parsing text into anything is the ordinary case for an Excel or legacy source, and the
        // dry run is where it gets tested - flagging every one of these would flag half the grid.
        return source == Family.TEXT;
    }

    /**
     * True when two columns can be compared to each other, as a join's {@code on} does.
     *
     * <p>Not {@link #isCompatible}: that asks whether a value can be *written* into a column, so it
     * lets anything through to a text destination. Comparing an integer to a varchar is not the
     * same act - PostgreSQL refuses it outright, and a join built on that pair fails the whole
     * read rather than one row.</p>
     */
    public boolean isComparable(String leftType, String rightType) {
        Family left = familyOf(leftType);
        Family right = familyOf(rightType);

        if (left == Family.OTHER || right == Family.OTHER) {
            return true;
        }
        if (left == right) {
            return true;
        }
        // The numeric families compare across the whole range without a cast, and so do a date and
        // a timestamp - PostgreSQL reads the date as midnight rather than refusing the operator.
        return (numeric(left) && numeric(right)) || (dateLike(left) && dateLike(right));
    }

    private static boolean numeric(Family family) {
        return family == Family.INTEGER || family == Family.DECIMAL;
    }

    /** TIME is deliberately absent: a time of day and a timestamp have no comparison operator. */
    private static boolean dateLike(Family family) {
        return family == Family.DATE || family == Family.TIMESTAMP;
    }

    private Family familyOf(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return Family.OTHER;
        }
        String type = rawType.trim().toLowerCase(Locale.ROOT);
        // information_schema hands back things like "character varying(120)" and "numeric(10,2)".
        int paren = type.indexOf('(');
        if (paren > 0) {
            type = type.substring(0, paren).trim();
        }

        return switch (type) {
            case "text", "varchar", "character varying", "char", "character", "bpchar", "name",
                 "citext" -> Family.TEXT;
            case "smallint", "integer", "int", "int2", "int4", "int8", "bigint", "serial",
                 "bigserial", "smallserial" -> Family.INTEGER;
            case "numeric", "decimal", "real", "double precision", "float", "float4", "float8",
                 "money" -> Family.DECIMAL;
            case "boolean", "bool" -> Family.BOOLEAN;
            case "date" -> Family.DATE;
            case "time", "time without time zone", "time with time zone", "timetz" -> Family.TIME;
            case "timestamp", "timestamp without time zone", "timestamp with time zone",
                 "timestamptz" -> Family.TIMESTAMP;
            case "uuid" -> Family.UUID;
            case "json", "jsonb" -> Family.JSON;
            case "bytea" -> Family.BINARY;
            default -> Family.OTHER;
        };
    }
}
