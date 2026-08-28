package com.migrator.app.service.migration.source;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.enums.profile.SourceKind;

import java.util.List;
import java.util.Map;

/**
 * Rows with named columns, from somewhere (platform review §8).
 *
 * <p>This interface is the seam the review asked for, and its shape is the substance of the
 * decision: <b>a source dataset is not a table</b>. It is a table, or a join of tables, or a sheet
 * in a workbook, or later a CSV or an endpoint - and nothing downstream is allowed to be able to
 * tell which. Everything past this point in the engine consumes {@code Map<String, Object>} keyed by
 * column name, and has done since slice 8; it did not need changing to accept Excel, which is how
 * you know the seam is in the right place.</p>
 *
 * <h3>The contract</h3>
 * <p>An implementation must be resumable through {@link #read}'s {@code afterKey}: given the key
 * returned by the previous batch, it returns strictly the rows after it, in a stable order. That is
 * what makes a run survive a pause, an application restart and a resume. Where a dataset genuinely
 * cannot be walked that way, {@link #keyColumnFor} returns null and the caller reads it in one pass
 * - honest, and unresumable mid-dataset, which preflight warns about rather than hiding.</p>
 *
 * <p>An implementation must also be able to <b>describe</b> a dataset without reading it, because
 * the mapping editor, preflight and the dry run all need to know the columns before a run exists.
 * For a database that is {@code information_schema}; for a workbook it is the header row.</p>
 */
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

    /**
     * A dataset's columns, without reading its rows.
     *
     * <p>Returned as {@link SchemaColumnRes} whatever the source is. A workbook has no types, no
     * primary keys and no foreign keys, and says so through that shape rather than through a
     * different one - so the mapping editor, the type checks and the auto-mapper work on a sheet
     * without knowing it is a sheet.</p>
     */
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

    /**
     * A cheap sample of the dataset - the first {@code limit} rows, unordered.
     *
     * <p>Separate from {@link #read} because it wants the opposite trade-off. A read is ordered
     * because it must resume; a sample must not be, because ordering a ten-million-row table to
     * decide which rows are "first" costs a sort of the whole table for a preview whose rows are
     * equally representative either way.</p>
     *
     * <p>This is what the dry run and the mapping preview call. Nothing about it is resumable and
     * nothing needs to be.</p>
     */
    List<Map<String, Object>> sample(SourceHandle source, TableMappingRes table,
                                     Map<String, List<SchemaColumnRes>> schemaByDataset, int limit);

    /**
     * Roughly how many rows the dataset holds, for the progress bar's denominator.
     *
     * <p>Allowed to be an estimate, and named so. A database answers from the planner's statistics
     * rather than counting ten million rows to draw a progress bar.</p>
     */
    long estimateRows(SourceHandle source, TableMappingRes table);
}
