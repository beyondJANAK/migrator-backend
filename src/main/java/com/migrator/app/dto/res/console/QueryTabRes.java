package com.migrator.app.dto.res.console;

import lombok.Builder;
import lombok.Getter;

/** One saved console tab, restored exactly as the user left it. */
@Getter
@Builder
public class QueryTabRes {

    private Long id;
    private Long connectionId;
    private String title;
    private String content;
    private int displayOrder;
}
