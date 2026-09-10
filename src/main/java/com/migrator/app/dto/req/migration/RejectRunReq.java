package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RejectRunReq {
    @NotBlank
    @Size(max = 1000)
    private String reason;
}
