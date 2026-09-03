package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One option in an audit filter — a table name, or an actor.
 *
 * <p>Its own type rather than the shared {@code DropdownRes}, whose {@code id} is a {@code Long}.
 * Neither key here is a number: a table is named, and an actor is a user id <em>or</em> the literal
 * {@code SYSTEM}. Forcing them through a numeric id would mean either dropping the system rows or
 * inventing a number for them, and both lose the one value that most needs to stay filterable.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditOptionRes {

    /** The value the filter sends back. */
    private String id;

    /** What the reader sees — a username where one resolves, the raw value otherwise. */
    private String name;
}
