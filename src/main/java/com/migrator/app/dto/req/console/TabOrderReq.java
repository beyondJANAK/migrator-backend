package com.migrator.app.dto.req.console;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** The complete tab order, sent at once so two tabs can never claim the same slot. */
@Getter
@Setter
public class TabOrderReq {

    @NotEmpty(message = "The tab order cannot be empty.")
    private List<Long> tabIds;
}
