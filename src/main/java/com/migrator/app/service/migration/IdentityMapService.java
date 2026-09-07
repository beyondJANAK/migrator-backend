package com.migrator.app.service.migration;

import com.migrator.app.entity.migration.MigrationIdMap;
import com.migrator.app.repo.migration.MigrationIdMapRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The identity map (docs/RELATIONSHIPS.md §3) and the idempotency ledger (platform review §19).
 *
 * <p>Two jobs from one table, and the second is the one that makes a run restartable. As each
 * entity is written, the key the destination assigned is recorded against its <i>business</i> key -
 * the tuple that identifies the thing in data terms rather than storage terms. Later mappings
 * needing a foreign key to it read the key back here, and types stop mattering: the destination key
 * is stored as text with its declared type beside it, so {@code uuid} to {@code bigserial} and
 * {@code bigint} to {@code uuid} are the same mechanism.</p>
 *
 * <p>Before writing anything, the engine asks whether the business key is already recorded. If it
 * is, an earlier attempt of this run wrote that row and it is skipped rather than duplicated. That
 * is the whole of idempotency, and it is why a resumed run can safely overlap the batch it was
 * interrupted in.</p>
 */
@Service
@RequiredArgsConstructor
public class IdentityMapService {

    /**
     * Rows held in memory per run.
     *
     * <p>Parent lookups are heavily skewed - a hundred thousand orders reference a few thousand
     * customers - so a small cache answers most of them. Bounded because the alternative is holding
     * a row per migrated entity in the heap, which is the thing the table exists to avoid.</p>
     */
    private static final int CACHE_SIZE = 20_000;

    /**
     * Separates the parts of a business key before hashing. A control character rather than a comma
     * because it cannot occur in ordinary data, and it is escaped anyway - without both,
     * {@code ["a,b", "c"]} and {@code ["a", "b,c"]} would hash alike and two different entities
     * would share one destination key.
     */
    private static final String KEY_SEPARATOR = "\u001f";
    private static final String KEY_SEPARATOR_ESCAPED = "\\u001f";
    /** Distinguishes a null part from an empty-string part, which are different business keys. */
    private static final String NULL_PART = "\u0000";

    /**
     * Marks an identity-map row that exists only so a run can be undone (slice 16).
     *
     * <p>A NUL character, because it cannot occur in a logical entity name anybody typed - which is
     * what guarantees a rollback row can never be returned by a business-key lookup and change what
     * the engine believes it has already written.</p>
     */
    static final String ROLLBACK_ENTITY_PREFIX = "\u0000";

    private final MigrationIdMapRepository idMapRepository;

    /**
     * A map bound to one run, for the length of it.
     *
     * <p>Stateful, and therefore created per run rather than injected: the cache belongs to a run
     * and a cache shared between two would answer one with the other's keys.</p>
     */
    public Session open(Long runId, Long resumedFromRunId) {
        return new Session(idMapRepository, runId, resumedFromRunId);
    }

    /** One run's view of the identity map. Not thread-safe; the orchestrator runs a table at a time. */
    public static final class Session {

        private final MigrationIdMapRepository repository;
        private final Long runId;
        private final Long previousRunId;
        private final Map<String, String> cache;
        /** Buffered so a batch of a thousand rows costs one insert rather than a thousand. */
        private final List<MigrationIdMap> pending = new ArrayList<>();

        private Session(MigrationIdMapRepository repository, Long runId, Long previousRunId) {
            this.repository = repository;
            this.runId = runId;
            // A resume is a new run continuing an old one's work, so "already written?" has to be
            // asked of both - otherwise the first batch after a resume re-inserts what was
            // committed just before the pause.
            this.previousRunId = previousRunId == null ? runId : previousRunId;
            this.cache = new LinkedHashMap<>(1024, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > CACHE_SIZE;
                }
            };
        }

        /** The destination key recorded for this business key, if the entity has been written. */
        public Optional<String> find(String logicalEntity, String businessKeyHash) {
            String key = logicalEntity + "|" + businessKeyHash;
            String cached = cache.get(key);
            if (cached != null) {
                return Optional.of(cached);
            }
            // A miss has to reach the table: the cache is bounded, so "not cached" and "not written"
            // are different answers and treating them as the same would duplicate rows.
            Optional<String> stored = repository
                    .findAcrossRuns(runId, previousRunId, logicalEntity, businessKeyHash)
                    .map(MigrationIdMap::getDestinationKey);
            stored.ifPresent(value -> cache.put(key, value));
            return stored;
        }

        /** Records a written entity. Buffered; {@link #flush()} is what makes it visible. */
        public void record(String logicalEntity, String businessKeyHash, String businessKeyText,
                           String destinationTable, String destinationKey, String keyType) {
            pending.add(MigrationIdMap.builder()
                    .runId(runId)
                    .logicalEntity(logicalEntity)
                    .businessKeyHash(businessKeyHash)
                    .businessKeyText(trim(businessKeyText, 1000))
                    .destinationTable(destinationTable)
                    .destinationKey(trim(destinationKey, 512))
                    .destinationKeyType(keyType)
                    .build());
            cache.put(logicalEntity + "|" + businessKeyHash, destinationKey);
        }

        /**
         * Records a written row that has no identity of its own (roadmap slice 16).
         *
         * <p>For mappings that declare no logical entity and no business key. Those are ordinary
         * table-to-table migrations - most of them - and before this they wrote nothing here at
         * all, which left rollback with no way to find the rows again. Now every inserted row is
         * recorded, so a run is undoable whether or not somebody configured cross-table identity for
         * an unrelated reason.</p>
         *
         * <p><b>Write-only.</b> The entity name is prefixed with a NUL, which cannot occur in a name
         * anybody typed, so {@link #find} can never match one of these and the engine's idempotency
         * path is untouched. The cache is not written either: these rows are never read back, and
         * filling a bounded LRU with entries nobody will ask for would evict the parent keys it
         * exists to hold.</p>
         *
         * <p>The cost is real and worth stating: a mapping that recorded nothing now records a row
         * per inserted row. That is what {@code releaseIdentityMap} is for once a run is settled and
         * no longer needs to be undoable.</p>
         */
        public void recordUntracked(String destinationTable, String destinationKey, String keyType) {
            pending.add(MigrationIdMap.builder()
                    .runId(runId)
                    .logicalEntity(trim(ROLLBACK_ENTITY_PREFIX + destinationTable, 100))
                    // Hashed rather than stored raw: the column is 64 characters and a destination
                    // key can be 512. Nothing reads this back, so it only has to be a value.
                    .businessKeyHash(sha256(destinationKey))
                    .businessKeyText(trim(destinationKey, 1000))
                    .destinationTable(destinationTable)
                    .destinationKey(trim(destinationKey, 512))
                    .destinationKeyType(keyType)
                    .build());
        }

        public boolean hasPending() {
            return !pending.isEmpty();
        }

        /**
         * Writes the buffer.
         *
         * <p>Called in the same transaction as the batch whose keys it holds. If it were not, a
         * crash between the two would leave rows in the destination that the map has no record of -
         * and the next attempt would write them again, which is precisely the duplication the map
         * exists to prevent.</p>
         */
        public void flush() {
            if (pending.isEmpty()) {
                return;
            }
            repository.saveAll(pending);
            pending.clear();
        }

        private String trim(String value, int max) {
            if (value == null) {
                return "";
            }
            return value.length() <= max ? value : value.substring(0, max);
        }
    }

    /**
     * A stable hash of the business key tuple.
     *
     * <p>SHA-256 rather than {@code String.hashCode}: this is an equality key across millions of
     * rows, and a 32-bit hash collides in practice at that scale - two different customers sharing a
     * bucket would have one silently adopt the other's destination key.</p>
     */
    public String hash(List<String> businessKeyValues) {
        return sha256(text(businessKeyValues));
    }

    /** The readable form of the same tuple, kept beside the hash for reading the table by hand. */
    public String text(List<String> businessKeyValues) {
        StringBuilder joined = new StringBuilder();
        for (String value : businessKeyValues) {
            if (!joined.isEmpty()) {
                joined.append(KEY_SEPARATOR);
            }
            joined.append(value == null
                    ? NULL_PART
                    : value.replace(KEY_SEPARATOR, KEY_SEPARATOR_ESCAPED));
        }
        return joined.toString();
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // Every JVM is required to ship SHA-256; if this one does not, nothing here is safe.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** Clears a run's rows. Only after it has succeeded - see the class comment on the entity. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void clear(Long runId) {
        idMapRepository.deleteAllByRun(runId);
    }
}
