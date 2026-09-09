package com.migrator.app.service.migration.source;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.enums.profile.SourceKind;

import java.util.List;
import java.util.Map;

public interface SourceReader {

    /** One batch of rows, and the key to continue from. */
    record Batch(List<Map<String, Object>> rows, String lastKey) {

        public boolean isEmpty() {
            return rows.isEmpty();
        }

        public static Batch empty(String lastKey) {
            return new Batch(List.of(), lastKey);
        }
    }

    /** Which source kind this reader serves. One reader per kind, resolved by {@link SourceReaders}. */
    SourceKind kind();

    /** The datasets available - table names, or sheet names. For the mapping editor's picker. */
    List<String> listDatasets(SourceHandle source);

    List<SchemaColumnRes> describe(SourceHandle source, String dataset);

    /**
     * The column a resumable read walks, or null when there is none.
     *
     * @param schema the dataset's columns, as {@link #describe} returned them
     */
    String keyColumnFor(SourceHandle source, TableMappingRes table, List<SchemaColumnRes> schema);

    /**
     * The next batch strictly after {@code afterKey}, or the whole dataset when there is no key.
     *
     * @param afterKey the previous batch's {@code lastKey}, or null to start at the beginning
     */
    Batch read(SourceHandle source, TableMappingRes table,
               Map<String, List<SchemaColumnRes>> schemaByDataset,
               String keyColumn, String afterKey, int batchSize);

    List<Map<String, Object>> sample(SourceHandle source, TableMappingRes table,
                                     Map<String, List<SchemaColumnRes>> schemaByDataset, int limit);

    long estimateRows(SourceHandle source, TableMappingRes table);
}
