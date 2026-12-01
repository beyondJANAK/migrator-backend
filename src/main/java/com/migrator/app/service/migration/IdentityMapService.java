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
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Application-side business identity index. DestinationLedger owns durable operation replay. */
@Service
@RequiredArgsConstructor
public class IdentityMapService {

    private static final int CACHE_SIZE = 20_000;

    /**
     * The namespace every derived key is generated under, fixed for the life of the product.
     *
     * <p>Changing it changes every key the strategy would derive, which would make a second run of
     * an existing profile insert a duplicate of every row rather than match what is there.</p>
     */
    private static final byte[] NAMESPACE = uuidBytes(
            UUID.fromString("6f1b9d2e-8f3a-5c47-9a52-1d4c7b0e6a11"));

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

    /**
     * The destination key a DETERMINISTIC_UUID mapping writes: a name-based UUID (version 5) over
     * the entity and its business key.
     *
     * <p>Derived rather than read back, which is the whole point of the strategy: a child row can
     * compute its parent's key from the same two facts, so a reference does not have to wait for
     * the parent to be written and be looked up afterwards. The same input always gives the same
     * UUID, so re-running a migration rewrites the rows it wrote before instead of duplicating
     * them.</p>
     *
     * <p>The entity is part of the name, so two tables whose natural keys collide - a customer 1
     * and an order 1 - do not derive the same key.</p>
     */
    public String deterministicKey(String logicalEntity, List<String> businessKeyValues) {
        byte[] name = (logicalEntity + "|" + text(businessKeyValues))
                .getBytes(StandardCharsets.UTF_8);
        MessageDigest sha1;
        try {
            sha1 = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is not available", e);
        }
        sha1.update(NAMESPACE);
        byte[] digest = sha1.digest(name);

        byte[] bytes = Arrays.copyOf(digest, 16);
        bytes[6] = (byte) ((bytes[6] & 0x0f) | 0x50);
        bytes[8] = (byte) ((bytes[8] & 0x3f) | 0x80);

        long high = 0;
        long low = 0;
        for (int index = 0; index < 8; index++) {
            high = (high << 8) | (bytes[index] & 0xffL);
        }
        for (int index = 8; index < 16; index++) {
            low = (low << 8) | (bytes[index] & 0xffL);
        }
        return new UUID(high, low).toString();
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

    private static byte[] uuidBytes(UUID uuid) {
        byte[] bytes = new byte[16];
        long high = uuid.getMostSignificantBits();
        long low = uuid.getLeastSignificantBits();
        for (int index = 0; index < 8; index++) {
            bytes[index] = (byte) (high >>> (8 * (7 - index)));
            bytes[8 + index] = (byte) (low >>> (8 * (7 - index)));
        }
        return bytes;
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
