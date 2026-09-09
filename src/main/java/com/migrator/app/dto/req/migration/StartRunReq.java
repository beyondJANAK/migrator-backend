package com.migrator.app.dto.req.migration;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class StartRunReq {

    private boolean confirmProduction = false;
}
