package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.service.migration.source.SourceHandle;
import com.migrator.app.service.migration.source.SourceReader;
import com.migrator.app.service.migration.source.SourceReaders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sampling the source, for the dry run and the mapping preview.
 *
 * <p>Once a builder of its own SQL, now a thin adapter over {@link SourceReader}. That change is
 * slice 11's, and it removed a real hazard rather than just some duplication: this class and
 * {@code KeysetSourceReader} each built their own select list and join clause for the same mapping,
 * so a preview projected columns through one copy and the run that followed projected them through
 * another. Two copies of "which columns does this mapping read" is exactly the pair that drifts, and
 * a preview that disagrees with its own run is worse than no preview.</p>
 *
 * <p>It also made the dry run work on a spreadsheet without a line of Excel-aware code here, which
 * is the platform review's §8 test applied to the one place it was easiest to fail.</p>
 */
@Component
@RequiredArgsConstructor
public class SourceRowReader {

    private final SourceReaders readers;

    /** The first {@code limit} rows of the mapping's source, composed across its joins. */
    public List<Map<String, Object>> read(SourceHandle source, TableMappingRes table,
                                          Map<String, List<SchemaColumnRes>> schemaByTable,
                                          int limit) {
        return readers.forSource(source).sample(source, table, schemaByTable, limit);
    }

    /**
     * Loads any source dataset this mapping needs that preflight has not already introspected.
     *
     * <p>For the preview, which runs on one mapping of a profile whose others may be unreadable:
     * preflight stops introspecting at the first failed connection, so its cache can legitimately be
     * missing the very table being previewed.</p>
     */
    public void ensureColumnsLoaded(SourceHandle source, TableMappingRes table,
                                    Map<String, List<SchemaColumnRes>> schemaByTable) {
        SourceReader reader = readers.forSource(source);
        List<String> datasets = new ArrayList<>();
        datasets.add(table.getSourceTable());
        if (table.getSourceJoins() != null) {
            table.getSourceJoins().forEach(join -> datasets.add(join.getJoinTable()));
        }
        for (String name : datasets) {
            schemaByTable.computeIfAbsent(name, missing -> {
                try {
                    return reader.describe(source, missing);
                } catch (RuntimeException e) {
                    // A dataset that cannot be described is one the preview will report as having
                    // no columns, which is a far better outcome than a 500 on the mapping editor.
                    return List.of();
                }
            });
        }
    }

    public long estimateRows(SourceHandle source, TableMappingRes table) {
        return readers.forSource(source).estimateRows(source, table);
    }
}
