package com.migrator.app.dto.res.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * A profile with its table mappings - what the wizard loads when it opens.
 *
 * <p>Composed rather than inherited: {@link ProfileRes} is the list row and stays that, and a
 * builder-based subclass of it would be a Lombok fight for no gain. Column mappings are
 * deliberately <b>not</b> included; a profile covering forty tables would carry hundreds of column
 * rows that the screen shows one table at a time anyway.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProfileDetailRes {

    private ProfileRes profile;

    private List<TableMappingRes> tables;

    /**
     * Why the profile cannot be activated yet, or empty when it can. Computed rather than stored,
     * because it depends on the mappings and would otherwise go stale on every edit.
     */
    private List<String> activationBlockers;
}
