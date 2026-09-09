package com.migrator.app.service.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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

/** Application-side business identity index. DestinationLedger owns durable operation replay. */
@Service
@RequiredArgsConstructor
public class IdentityMapService {

    private static final int CACHE_SIZE = 20_000;

    /** Printable reserved namespace; mapping validation excludes it. */
    static final String ROLLBACK_ENTITY_PREFIX = "__migrator_rollback__:";

    private final MigrationIdMapRepository idMapRepository;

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

        /** Persists application identities in the same transaction as the checkpoint. */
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

    public String hash(List<String> businessKeyValues) {
        return sha256(text(businessKeyValues));
    }

    /** The readable form of the same tuple, kept beside the hash for reading the table by hand. */
    public String text(List<String> businessKeyValues) {
        // Versioned JSON preserves nulls, empty leading parts, escapes and tuple boundaries.
        try {
            return "v2:" + new ObjectMapper().writeValueAsString(businessKeyValues);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot encode business key", e);
        }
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
