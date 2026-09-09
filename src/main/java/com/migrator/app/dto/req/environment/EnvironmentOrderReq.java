package com.migrator.app.dto.req.environment;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class EnvironmentOrderReq {

    @NotEmpty
    private List<Long> environmentIds;
}
