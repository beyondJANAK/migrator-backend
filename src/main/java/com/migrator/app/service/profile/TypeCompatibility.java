package com.migrator.app.service.profile;

import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Whether a source column's type can plausibly land in a destination column's
 * (Project_Requirement.md §9 "Data Type Conversion").
 *
 * <p>A <b>warning</b>, never a gate. Postgres accepts far more than a type-name comparison would
 * predict - an integer into {@code text} is fine, a {@code varchar} into {@code date} works right
 * up until the row containing {@code "N/A"} - and refusing those up front would block conversions
 * that are the entire reason someone is writing a transformation. So this answers "is this worth
 * flagging", and the dry run in slice 7 answers "does it actually work", against real values.</p>
 *
 * <p>The type <i>names</i> below are PostgreSQL's, which is the only vendor supported today. When
 * other SQL databases are added, this class is one of the vendor seams: the families are generic
 * and stay, and {@code familyOf} grows a per-dialect name table rather than the rest of the
 * platform learning about vendors.</p>
 */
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
