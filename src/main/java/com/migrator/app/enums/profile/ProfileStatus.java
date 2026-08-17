package com.migrator.app.enums.profile;

/**
 * Lifecycle of a migration profile (Project_Requirement.md §5 "Draft Mode", "Activate /
 * Deactivate").
 *
 * <p>Three states rather than a boolean, because "not runnable yet" and "deliberately retired" are
 * different situations and the difference matters when someone opens the list looking for
 * something to run. A {@link #DRAFT} profile is still being built and has never been usable; an
 * {@link #INACTIVE} one was complete and was switched off. Only {@link #ACTIVE} may be executed,
 * which is checked when a run is started rather than assumed from the row.</p>
 *
 * <p>All three are orthogonal to the soft-delete flag every entity carries - deleting removes the
 * profile from the app, deactivating leaves it fully editable.</p>
 */
public enum ProfileStatus {
    DRAFT,
    ACTIVE,
    INACTIVE
}
