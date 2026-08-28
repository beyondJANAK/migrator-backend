package com.migrator.app.service.migration;

import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.Getter;

/**
 * One value could not be produced. Carries the category rather than only a message, because that
 * is what the report groups by (platform review §27).
 *
 * <p>Unchecked, and deliberately cheap: a dry run over a bad column throws one of these per row,
 * so the stack trace is suppressed - nobody reads the stack of "this date did not parse", and
 * filling one in five thousand times is the difference between a fast check and a slow one.</p>
 */
@Getter
public class RowValueException extends RuntimeException {

    private final MigrationErrorCategory category;

    /** The value that caused it, as text, for the one example the report shows. Nullable. */
    private final transient Object offendingValue;

    /**
     * The database's own code where the failure came from one - a PostgreSQL SQLSTATE. Null for a
     * failure this platform detected itself, which is most of them.
     *
     * <p>Kept apart from the message because it is the stable half: messages are localised and
     * change between versions, while {@code 23505} has meant "unique violation" throughout.</p>
     */
    private final String errorCode;

    public RowValueException(MigrationErrorCategory category, String message, Object offendingValue) {
        this(category, message, offendingValue, null);
    }

    public RowValueException(MigrationErrorCategory category, String message, Object offendingValue,
                             String errorCode) {
        super(message, null, false, false);
        this.category = category;
        this.offendingValue = offendingValue;
        this.errorCode = errorCode;
    }

    public RowValueException(MigrationErrorCategory category, String message) {
        this(category, message, null, null);
    }
}
