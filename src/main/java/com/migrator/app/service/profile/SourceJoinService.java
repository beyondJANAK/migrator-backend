package com.migrator.app.service.profile;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.dto.req.profile.SourceJoinReq;
import com.migrator.app.dto.req.profile.TableMappingReq;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.entity.profile.ProfileSourceJoin;
import com.migrator.app.repo.profile.ProfileSourceJoinRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Joined source tables (docs/RELATIONSHIPS.md §5) - the widening case, where one destination row
 * draws its columns from more than one source table.
 *
 * <p>Split out of {@link MappingService} for the same reason {@link ColumnRuleService} was: these
 * are children of a mapping with a lifecycle of their own - replaced wholesale when the mapping is
 * saved, cleared when it is deleted, re-pointed when the profile is duplicated - and keeping that
 * in one place is what stops the next child table quietly leaking rows on delete.</p>
 *
 * <p>They have no endpoints. A join travels inside its table mapping, saved in the same request and
 * transaction, because column mappings name its columns by alias: a join written separately could
 * fail and leave a mapping whose columns refer to a table that is not there.</p>
 */
@Service
@RequiredArgsConstructor
public class SourceJoinService {

    /**
     * A mapping composing its row from this many tables is a view, and belongs in the source
     * database as one - where it can be indexed, explained and tested.
     */
    private static final int MAX_JOINS = 5;

    private final ProfileSourceJoinRepository sourceJoinRepository;

    /**
     * Checks one table mapping's joins before anything is written.
     *
     * <p>{@code baseTable} is the mapping's own source table, which doubles as an alias: a join
     * calling itself by that name would make every unqualified column ambiguous in the opposite
     * direction from the one the alias exists to fix.</p>
     */
    public void assertJoinsValid(TableMappingReq row) {
        List<SourceJoinReq> joins = orEmpty(row.getSourceJoins());
        if (joins.isEmpty()) {
            return;
        }
        if (joins.size() > MAX_JOINS) {
            throw new BadRequestException("A mapping may join at most " + MAX_JOINS
                    + " extra source tables. " + row.getSourceTable()
                    + " would be better served by a view in the source database.");
        }

        Set<String> aliases = new HashSet<>();
        aliases.add(row.getSourceTable().trim().toLowerCase());
        for (SourceJoinReq join : joins) {
            String alias = join.getAlias().trim();
            if (alias.contains(".")) {
                throw new BadRequestException("The alias " + alias
                        + " cannot contain a dot - it is the part in front of one.");
            }
            if (!aliases.add(alias.toLowerCase())) {
                throw new BadRequestException("Two sources on " + row.getSourceTable()
                        + " are both called " + alias + ", so a column named after it is ambiguous.");
            }
            assertJoinOnValid(join, row.getSourceTable());
        }
    }

    /** Replaces one table mapping's joins with what was submitted. */
    public void replaceJoins(Long profileId, Long tableMappingId, TableMappingReq row) {
        sourceJoinRepository.deleteAllByTableMapping(tableMappingId);

        List<ProfileSourceJoin> joins = new ArrayList<>();
        int order = 0;
        for (SourceJoinReq join : orEmpty(row.getSourceJoins())) {
            joins.add(ProfileSourceJoin.builder()
                    .tableMappingId(tableMappingId)
                    .profileId(profileId)
                    .joinType(join.getJoinType())
                    .joinSchema(blankToNull(join.getJoinSchema()))
                    .joinTable(join.getJoinTable().trim())
                    .alias(join.getAlias().trim())
                    .joinOn(normaliseJoinOn(join.getJoinOn()))
                    // The list's own order is the join order; a number the client also had to keep
                    // straight could only disagree with it.
                    .executionOrder(order++)
                    .build());
        }
        sourceJoinRepository.saveAll(joins);
    }

    /**
     * Copies a profile's joins onto a duplicate of it. {@code tableIdByOriginal} re-points them,
     * because the copied table mappings are new rows: a join left pointing at the original would
     * mean editing one profile changed the other.
     */
    public void copyForProfile(Long sourceProfileId, Long targetProfileId,
                               Map<Long, Long> tableIdByOriginal) {
        List<ProfileSourceJoin> copies = new ArrayList<>();
        for (ProfileSourceJoin join : sourceJoinRepository.findByProfile(sourceProfileId)) {
            Long target = tableIdByOriginal.get(join.getTableMappingId());
            if (target == null) {
                continue;
            }
            copies.add(ProfileSourceJoin.builder()
                    .tableMappingId(target)
                    .profileId(targetProfileId)
                    .joinType(join.getJoinType())
                    .joinSchema(join.getJoinSchema())
                    .joinTable(join.getJoinTable())
                    .alias(join.getAlias())
                    .joinOn(join.getJoinOn())
                    .executionOrder(join.getExecutionOrder())
                    .build());
        }
        sourceJoinRepository.saveAll(copies);
    }

    public void deleteForTableMapping(Long tableMappingId) {
        sourceJoinRepository.deleteAllByTableMapping(tableMappingId);
    }

    public void deleteForProfile(Long profileId) {
        sourceJoinRepository.deleteAllByProfile(profileId);
    }

    /** Every join for a profile, indexed by table mapping - one query for the whole list. */
    public Map<Long, List<SourceJoinRes>> loadForProfile(Long profileId) {
        Map<Long, List<SourceJoinRes>> byMapping = new HashMap<>();
        for (ProfileSourceJoin join : sourceJoinRepository.findByProfile(profileId)) {
            byMapping.computeIfAbsent(join.getTableMappingId(), key -> new ArrayList<>())
                    .add(toRes(join));
        }
        return byMapping;
    }

    /** The aliases one mapping's columns may qualify themselves with, its own source table included. */
    public Set<String> aliasesOf(String sourceTable, List<SourceJoinRes> joins) {
        Set<String> aliases = new HashSet<>();
        aliases.add(sourceTable.trim().toLowerCase());
        for (SourceJoinRes join : orEmpty(joins)) {
            aliases.add(join.getAlias().toLowerCase());
        }
        return aliases;
    }

    // --- internals ----------------------------------------------------------------------------

    /**
     * The join condition, as {@code baseColumn = joinColumn} pairs.
     *
     * <p>Deliberately not free-form SQL. A condition the user types is a condition the engine has
     * to interpolate into a query, which is how a mapping screen becomes an injection point; and
     * column pairs are what a join actually is in every case this feature exists for.</p>
     */
    private void assertJoinOnValid(SourceJoinReq join, String baseTable) {
        List<String> pairs = splitCsv(join.getJoinOn());
        if (pairs.isEmpty()) {
            throw new BadRequestException("The join to " + join.getJoinTable()
                    + " needs the columns that match it to " + baseTable + ".");
        }
        for (String pair : pairs) {
            String[] sides = pair.split("=");
            if (sides.length != 2 || sides[0].isBlank() || sides[1].isBlank()) {
                throw new BadRequestException("The join to " + join.getJoinTable()
                        + " has \"" + pair + "\", which is not a pair of columns."
                        + " Write each one as base_column = joined_column.");
            }
            assertPlainIdentifier(sides[0].trim(), join.getJoinTable());
            assertPlainIdentifier(sides[1].trim(), join.getJoinTable());
        }
    }

    /**
     * A column name and nothing else. The engine builds the join clause from these, so anything
     * that is not an identifier has no reading here that is not an attempt at something else.
     */
    private void assertPlainIdentifier(String value, String joinTable) {
        if (!value.matches("[A-Za-z_][A-Za-z0-9_$]*")) {
            throw new BadRequestException("\"" + value + "\" in the join to " + joinTable
                    + " is not a column name.");
        }
    }

    /** Stored with one spacing so two identical conditions do not read as different ones. */
    private String normaliseJoinOn(String joinOn) {
        List<String> pairs = new ArrayList<>();
        for (String pair : splitCsv(joinOn)) {
            String[] sides = pair.split("=");
            pairs.add(sides[0].trim() + " = " + sides[1].trim());
        }
        return String.join(", ", pairs);
    }

    private List<String> splitCsv(String value) {
        if (value == null) {
            return List.of();
        }
        List<String> parts = new ArrayList<>();
        for (String part : value.split(",")) {
            if (!part.isBlank()) {
                parts.add(part.trim());
            }
        }
        return parts;
    }

    private SourceJoinRes toRes(ProfileSourceJoin join) {
        return SourceJoinRes.builder()
                .id(join.getId())
                .joinType(join.getJoinType())
                .joinSchema(join.getJoinSchema())
                .joinTable(join.getJoinTable())
                .alias(join.getAlias())
                .joinOn(join.getJoinOn())
                .executionOrder(join.getExecutionOrder())
                .build();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
