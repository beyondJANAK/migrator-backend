package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** One source row as it would arrive in the destination. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PreviewRowRes {

    /** Position in the sample, 1-based - the row has no id the preview can rely on. */
    private int rowNumber;

    /** False when something on the row would stop it being written. */
    private boolean valid;

    private List<PreviewValueRes> values;
}
