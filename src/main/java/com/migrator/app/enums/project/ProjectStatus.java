package com.migrator.app.enums.project;

/**
 * Lifecycle state of a project (Project_Requirement.md §2).
 *
 * <p>Deliberately separate from the soft-delete flag every entity carries. Archiving is a
 * reversible business decision - the project and its history stay fully readable, it just drops out
 * of the working set - whereas deleting removes it from the app entirely.</p>
 */
public enum ProjectStatus {
    ACTIVE,
    ARCHIVED
}
