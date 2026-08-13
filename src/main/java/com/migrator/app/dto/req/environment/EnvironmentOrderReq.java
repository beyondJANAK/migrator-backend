package com.migrator.app.dto.req.environment;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * The project's environments in the order they should appear (§3, "Change display order"). The
 * whole ordering is sent at once rather than a move-up / move-down delta, so a drag-and-drop
 * reorder is one request and can never leave two environments claiming the same slot.
 */
@Getter
@Setter
public class EnvironmentOrderReq {

    @NotEmpty
    private List<Long> environmentIds;
}
