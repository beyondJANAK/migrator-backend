package com.migrator.app.dto.req.project;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class ProjectMemberReq {

    @NotNull
    private Long userId;}
