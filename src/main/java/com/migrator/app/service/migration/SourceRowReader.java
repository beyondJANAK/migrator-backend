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
