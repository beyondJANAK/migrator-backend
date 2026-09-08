package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.LookupRuleRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves a foreign key while a row is being composed (Project_Requirement.md §11).
 *
 * <p>Two mechanisms, and only one of them can be exercised without writing anything. A
 * {@code DESTINATION_QUERY} rule searches a real table, so a dry run answers it exactly - and
 * finding that a lookup resolves for none of the sampled rows is one of the most valuable things a
 * dry run can report. An {@code IDENTITY_MAP} rule reads keys that this run has not assigned yet,
 * because nothing has been written; there is no honest way to answer it early, so it is reported as
 * deferred rather than guessed at, and preflight checks separately that the entity is produced at
 * all.</p>
 *
 * <p>Resolved values are cached per rule for the life of the resolver, which is one dry run. The
 * profile's own {@code cacheResults} flag is honoured because it means something specific: turn it
 * off when the run also writes to the table being looked up, where a cached hit would be a stale
 * answer rather than a fast one.</p>
 */
@Component
@RequiredArgsConstructor
public class LookupResolver {

    /** A value that resolved to nothing, distinguished from one that resolved to null. */
    private static final Object MISS = new Object();

    private final DynamicDataSourceService dataSourceService;

    /**
     * A resolver bound to one destination connection, for the length of one dry run.
     *
     * <p>Stateful on purpose - the cache is the state - and therefore created per run rather than
     * injected. A cache shared between two runs against two databases would answer one with the
     * other's keys.</p>
     */
    public Session open(DbConnection destination) {
        return new Session(dataSourceService.jdbcTemplate(destination), schemaOf(destination));
    }

    /** How many rows an identity-map lookup could not be checked for, and what it wanted. */
    public static final class Session {

        private final JdbcTemplate jdbc;
        private final String defaultSchema;
        private final Map<String, Map<Object, Object>> caches = new HashMap<>();
        private final Map<String, Long> deferred = new HashMap<>();

        private Session(JdbcTemplate jdbc, String defaultSchema) {
            this.jdbc = jdbc;
            this.defaultSchema = defaultSchema;
        }

        /**
         * The key to write for this column, or a {@link RowValueException} carrying why not.
         *
         * <p>The five {@code onMissing} actions are honoured here rather than by the caller,
         * because "skip the row" and "write null" are not error handling - they are the configured
         * answer, and a dry run that reported them as failures would misrepresent what a real run
         * would do.</p>
         */
        public Object resolve(ColumnMappingRes mapping, Object sourceValue) {
            LookupRuleRes rule = mapping.getLookup();
            if (rule == null) {
                throw new RowValueException(MigrationErrorCategory.RELATIONSHIP,
                        mapping.getDestinationColumn() + " is a lookup with no rule to resolve it.");
            }
            if (rule.getResolveVia() == ResolveVia.IDENTITY_MAP) {
                // Counted, not failed. Whether it will resolve depends on a run that has not
                // happened, and calling that a failure would make every profile using the identity
                // map look broken in every dry run.
                deferred.merge(rule.getSourceEntity() == null ? "?" : rule.getSourceEntity(),
                        1L, Long::sum);
                return null;
            }
            // Nothing to look up. Whether that is allowed is the destination column's business,
            // and its NOT NULL check is what answers it.
            if (sourceValue == null) {
                return null;
            }

            Object resolved = query(rule, sourceValue);
            if (resolved != MISS) {
                return resolved;
            }
            return onMissing(mapping, rule, sourceValue);
        }

        private Object onMissing(ColumnMappingRes mapping, LookupRuleRes rule, Object sourceValue) {
            LookupMissingAction action = rule.getOnMissing();
            return switch (action) {
                case LEAVE_NULL -> null;
                case USE_DEFAULT -> rule.getDefaultValue();
                // A dry run does not create anything, so this reports what the run would do rather
                // than pretending the parent is already there.
                case CREATE_MISSING -> throw new RowValueException(
                        MigrationErrorCategory.RELATIONSHIP,
                        "No " + rule.getLookupTable() + " matches \"" + sourceValue
                                + "\"; a real run would create one.", sourceValue);
                case SKIP_ROW -> throw new RowValueException(MigrationErrorCategory.RELATIONSHIP,
                        "No " + rule.getLookupTable() + " matches \"" + sourceValue
                                + "\"; the row would be skipped.", sourceValue);
                case FAIL_ROW -> throw new RowValueException(MigrationErrorCategory.RELATIONSHIP,
                        "No " + rule.getLookupTable() + " matches \"" + sourceValue + "\".",
                        sourceValue);
            };
        }

        private Object query(LookupRuleRes rule, Object sourceValue) {
            String key = cacheKey(rule);
            Map<Object, Object> cache = rule.isCacheResults()
                    ? caches.computeIfAbsent(key, ignored -> new java.util.LinkedHashMap<>(256, 0.75f, true) {
                        @Override protected boolean removeEldestEntry(Map.Entry<Object,Object> entry) { return size() > 2000; }
                    })
                    : null;
            if (cache != null && cache.containsKey(sourceValue)) {
                return cache.get(sourceValue);
            }

            Object resolved;
            try {
                // Identifiers are quoted rather than parameterised because SQL has no parameter for
                // a table or column name. They come from the profile, not from a request, and the
                // quoting is what keeps a name with a space or a capital from being reinterpreted.
                String sql = "select %s from %s where %s = ? limit 1".formatted(
                        quote(rule.getReturnColumn()),
                        qualify(rule.getLookupSchema(), rule.getLookupTable()),
                        quote(rule.getMatchColumn()));
                resolved = jdbc.queryForObject(sql, Object.class, sourceValue);
            } catch (EmptyResultDataAccessException e) {
                resolved = MISS;
            } catch (DataAccessException e) {
                // The rule itself does not work - a table or column that is not there. Preflight
                // reports that properly; here it must not be mistaken for "no match".
                throw new RowValueException(MigrationErrorCategory.RELATIONSHIP,
                        "The lookup against " + rule.getLookupTable() + " failed: "
                                + rootMessage(e), sourceValue);
            }
            if (cache != null) {
                cache.put(sourceValue, resolved);
            }
            return resolved;
        }

        /** Entities whose keys could not be checked yet, and how many rows wanted each. */
        public Map<String, Long> deferredEntities() {
            return Map.copyOf(deferred);
        }

        private String cacheKey(LookupRuleRes rule) {
            return qualify(rule.getLookupSchema(), rule.getLookupTable())
                    + "." + rule.getMatchColumn() + "->" + rule.getReturnColumn();
        }

        private String qualify(String schema, String table) {
            return quote(schema == null || schema.isBlank() ? defaultSchema : schema)
                    + "." + quote(table);
        }
    }

    private static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private static String schemaOf(DbConnection connection) {
        String schema = connection.getSchemaName();
        return schema == null || schema.isBlank() ? "public" : schema;
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? error.toString() : cause.getMessage();
    }
}
